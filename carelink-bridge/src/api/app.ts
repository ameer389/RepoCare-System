/**
 * The bridge's HTTP surface: four authenticated internal POST endpoints and
 * an unauthenticated, information-free liveness probe.
 *
 * Request pipeline (order matters):
 *   route -> method -> SHARED SECRET -> content-type -> size-limited body ->
 *   JSON parse -> strict schema -> CareLink operation -> response
 *
 * Authentication happens before the body is read, so an unauthenticated
 * caller cannot make the bridge buffer or parse anything.
 *
 * Built on node:http directly (no framework) to keep the dependency surface
 * minimal for a component that handles CareLink tokens.
 */
import http from 'node:http';
import type { BridgeConfig } from '../config/env.js';
import { CareLinkOperationError, CareLinkService } from '../carelink/service.js';
import { MedtronicErrorCode, isRetryable, requiresReauth } from '../carelink/errors.js';
import { BRIDGE_TOKEN_HEADER, secretMatches } from './auth.js';
import { BridgeLogger } from './logger.js';
import {
  resolveContext,
  validateAuthorizeUrl,
  validateExchange,
  validateRefresh,
  validateSync,
  type Validated,
} from './schemas.js';

/** Bridge-level (non-CareLink) error codes. */
export const BridgeErrorCode = {
  UNAUTHORIZED: 'BRIDGE_UNAUTHORIZED',
  NOT_FOUND: 'BRIDGE_NOT_FOUND',
  METHOD_NOT_ALLOWED: 'BRIDGE_METHOD_NOT_ALLOWED',
  UNSUPPORTED_MEDIA_TYPE: 'BRIDGE_UNSUPPORTED_MEDIA_TYPE',
  PAYLOAD_TOO_LARGE: 'BRIDGE_PAYLOAD_TOO_LARGE',
  MALFORMED_JSON: 'BRIDGE_MALFORMED_JSON',
  INVALID_REQUEST: 'BRIDGE_INVALID_REQUEST',
  INTERNAL_ERROR: 'BRIDGE_INTERNAL_ERROR',
} as const;

type RouteName = 'authorize-url' | 'exchange' | 'sync' | 'refresh';

const ROUTES: Record<string, RouteName> = {
  '/carelink/authorize-url': 'authorize-url',
  '/carelink/exchange': 'exchange',
  '/carelink/sync': 'sync',
  '/carelink/refresh': 'refresh',
};

export interface BridgeDeps {
  service?: CareLinkService;
  logger?: BridgeLogger;
}

class HttpError extends Error {
  constructor(
    public readonly status: number,
    public readonly code: string,
    message: string,
    public readonly issues?: string[],
  ) {
    super(message);
  }
}

interface Reply {
  status: number;
  body: unknown;
  errorCode?: string;
}

export function createBridgeServer(config: BridgeConfig, deps: BridgeDeps = {}): http.Server {
  const service = deps.service ?? new CareLinkService({ deadlineMs: config.upstreamDeadlineMs });
  const logger = deps.logger ?? new BridgeLogger();

  const server = http.createServer((req, res) => {
    const started = Date.now();
    const path = (req.url ?? '/').split('?')[0] ?? '/';
    const routeName = ROUTES[path] ?? (path === '/healthz' ? 'healthz' : 'unknown');

    handle(req, path)
      .catch((err: unknown): Reply => {
        if (err instanceof HttpError) {
          return {
            status: err.status,
            errorCode: err.code,
            body: { error: { code: err.code, message: err.message, ...(err.issues ? { issues: err.issues } : {}) } },
          };
        }
        logger.fault(routeName, err);
        return {
          status: 500,
          errorCode: BridgeErrorCode.INTERNAL_ERROR,
          body: { error: { code: BridgeErrorCode.INTERNAL_ERROR, message: 'Internal bridge error' } },
        };
      })
      .then((reply) => {
        send(res, reply.status, reply.body);
        logger.request({
          route: routeName,
          method: req.method ?? '?',
          status: reply.status,
          durationMs: Date.now() - started,
          ...(reply.errorCode ? { errorCode: reply.errorCode } : {}),
        });
      });
  });

  // Bounded socket behaviour.
  server.requestTimeout = config.upstreamDeadlineMs + 30_000;
  server.headersTimeout = 15_000;
  server.keepAliveTimeout = 5_000;
  server.maxHeadersCount = 50;

  async function handle(req: http.IncomingMessage, path: string): Promise<Reply> {
    if (path === '/healthz') {
      if (req.method !== 'GET') throw new HttpError(405, BridgeErrorCode.METHOD_NOT_ALLOWED, 'Method not allowed');
      drain(req);
      return { status: 200, body: { status: 'ok' } };
    }

    const route = ROUTES[path];
    if (!route) {
      drain(req);
      throw new HttpError(404, BridgeErrorCode.NOT_FOUND, 'Not found');
    }
    if (req.method !== 'POST') {
      drain(req);
      throw new HttpError(405, BridgeErrorCode.METHOD_NOT_ALLOWED, 'Method not allowed');
    }
    if (!secretMatches(req.headers[BRIDGE_TOKEN_HEADER], config.secret)) {
      drain(req);
      throw new HttpError(401, BridgeErrorCode.UNAUTHORIZED, 'Missing or invalid bridge credentials');
    }
    const contentType = (req.headers['content-type'] ?? '').split(';')[0]!.trim().toLowerCase();
    if (contentType !== 'application/json') {
      drain(req);
      throw new HttpError(415, BridgeErrorCode.UNSUPPORTED_MEDIA_TYPE, 'Content-Type must be application/json');
    }

    const raw = await readBody(req, config.maxBodyBytes);
    let body: unknown;
    try {
      body = JSON.parse(raw);
    } catch {
      throw new HttpError(400, BridgeErrorCode.MALFORMED_JSON, 'Request body is not valid JSON');
    }

    try {
      return await dispatch(route, body);
    } catch (err) {
      if (err instanceof CareLinkOperationError) return carelinkFailure(err);
      throw err;
    }
  }

  async function dispatch(route: RouteName, body: unknown): Promise<Reply> {
    switch (route) {
      case 'authorize-url': {
        const v = valid(validateAuthorizeUrl(body));
        const result = await service.authorizeUrl({
          region: v.region ?? config.defaults.region,
          challenge: v.challenge,
          state: v.state,
        });
        return { status: 200, body: result };
      }
      case 'exchange': {
        const v = valid(validateExchange(body));
        const session = await service.exchange({
          region: v.region ?? config.defaults.region,
          code: v.code,
          verifier: v.verifier,
        });
        return { status: 200, body: { session } };
      }
      case 'sync': {
        const v = valid(validateSync(body, config.tokenHostSuffixes));
        const result = await service.sync({
          username: v.username,
          session: v.session,
          context: resolveContext(v, config.defaults),
          sgvLimit: v.sgvLimit ?? config.defaults.sgvLimit,
        });
        return {
          status: 200,
          body: { ...result, readingCount: result.readings.length, fetchedAt: new Date().toISOString() },
        };
      }
      case 'refresh': {
        const v = valid(validateRefresh(body, config.tokenHostSuffixes));
        const session = await service.refresh({ session: v.session });
        return { status: 200, body: { session } };
      }
    }
  }

  return server;
}

function valid<T>(r: Validated<T>): T {
  if (!r.ok) throw new HttpError(400, BridgeErrorCode.INVALID_REQUEST, 'Request failed validation', r.issues);
  return r.value;
}

/**
 * CareLink-side failures: 502, or 500 for our own fault. The body carries
 * the classified code, its safe message and the two decision flags Spring
 * needs. If tokens were refreshed before the failure, the new session is
 * included and MUST be persisted by the caller.
 */
function carelinkFailure(err: CareLinkOperationError): Reply {
  const { code, message } = err.classified;
  const status = code === MedtronicErrorCode.INTERNAL_ERROR ? 500 : 502;
  return {
    status,
    errorCode: code,
    body: {
      error: { code, message, retryable: isRetryable(code), requiresReauth: requiresReauth(code) },
      sessionRefreshed: err.session !== null,
      session: err.session,
    },
  };
}

function readBody(req: http.IncomingMessage, limit: number): Promise<string> {
  const declared = Number(req.headers['content-length']);
  if (Number.isFinite(declared) && declared > limit) {
    drain(req);
    return Promise.reject(new HttpError(413, BridgeErrorCode.PAYLOAD_TOO_LARGE, 'Request body too large'));
  }
  return new Promise((resolve, reject) => {
    const chunks: Buffer[] = [];
    let size = 0;
    let failed = false;
    req.on('data', (chunk: Buffer) => {
      if (failed) return;
      size += chunk.length;
      if (size > limit) {
        failed = true;
        chunks.length = 0;
        reject(new HttpError(413, BridgeErrorCode.PAYLOAD_TOO_LARGE, 'Request body too large'));
        return;
      }
      chunks.push(chunk);
    });
    req.on('end', () => {
      if (!failed) resolve(Buffer.concat(chunks).toString('utf8'));
    });
    req.on('error', () => {
      if (!failed) {
        failed = true;
        reject(new HttpError(400, BridgeErrorCode.MALFORMED_JSON, 'Request body could not be read'));
      }
    });
  });
}

/** Discard an unread body so the socket can be reused or closed cleanly. */
function drain(req: http.IncomingMessage): void {
  req.resume();
}

function send(res: http.ServerResponse, status: number, body: unknown): void {
  if (res.headersSent) return;
  const payload = JSON.stringify(body);
  res.writeHead(status, {
    'Content-Type': 'application/json; charset=utf-8',
    'Content-Length': Buffer.byteLength(payload),
    'Cache-Control': 'no-store',
    'X-Content-Type-Options': 'nosniff',
    ...(status === 405 ? { Allow: 'POST' } : {}),
    ...(status === 413 ? { Connection: 'close' } : {}),
  });
  res.end(payload);
}
