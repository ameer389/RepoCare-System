/**
 * Test helpers. Everything here is SYNTHETIC: no real account, token, code,
 * username or glucose value. The mock axios adapter replaces the network for
 * every axios call (global and axios.create instances), and an unmatched
 * request FAILS the test instead of reaching CareLink.
 */
import http from 'node:http';
import type { AddressInfo } from 'node:net';
import axios, { AxiosError, type AxiosAdapter, type InternalAxiosRequestConfig } from 'axios';
import { createBridgeServer } from '../src/api/app.js';
import { BridgeLogger } from '../src/api/logger.js';
import { loadConfig, type BridgeConfig } from '../src/config/env.js';
import { CareLinkService } from '../src/carelink/service.js';
import type { MedtronicSession } from '../src/carelink/types.js';

export const TEST_SECRET = 'test-secret-0123456789-abcdefghijklmnop';

export function testConfig(overrides: Record<string, string> = {}): BridgeConfig {
  return loadConfig({ CARELINK_BRIDGE_SECRET: TEST_SECRET, CARELINK_BRIDGE_PORT: '4100', ...overrides });
}

// ---------------------------------------------------------------------------
// Mock network
// ---------------------------------------------------------------------------

export interface MockRequest {
  method: string;
  url: string;
  headers: Record<string, string>;
  body: string;
}

export interface MockResponse {
  status: number;
  data?: unknown;
  headers?: Record<string, string>;
  delayMs?: number;
  /** Simulate a transport failure instead of an HTTP response. */
  networkError?: string;
}

export type MockHandler = (req: MockRequest) => MockResponse | undefined;

export interface MockNetwork {
  requests: MockRequest[];
  unmatched: MockRequest[];
  restore(): void;
}

export function installMockNetwork(handler: MockHandler): MockNetwork {
  const previous = axios.defaults.adapter;
  const net: MockNetwork = { requests: [], unmatched: [], restore: () => { axios.defaults.adapter = previous; } };

  const adapter: AxiosAdapter = async (config: InternalAxiosRequestConfig) => {
    const headers: Record<string, string> = {};
    const raw = config.headers?.toJSON?.() ?? {};
    for (const [k, v] of Object.entries(raw)) if (v !== undefined && v !== null) headers[k.toLowerCase()] = String(v);
    const req: MockRequest = {
      method: (config.method ?? 'get').toUpperCase(),
      url: config.url ?? '',
      headers,
      body: typeof config.data === 'string' ? config.data : config.data ? JSON.stringify(config.data) : '',
    };
    net.requests.push(req);

    const res = handler(req);
    if (!res) {
      net.unmatched.push(req);
      throw new AxiosError('unmocked request', 'ERR_UNMOCKED', config);
    }
    if (res.delayMs) await new Promise((r) => setTimeout(r, res.delayMs));
    if (res.networkError) {
      throw new AxiosError('connect ' + res.networkError, res.networkError, config);
    }
    const response = {
      data: res.data,
      status: res.status,
      statusText: String(res.status),
      headers: res.headers ?? {},
      config,
      request: {},
    };
    const ok = config.validateStatus ? config.validateStatus(res.status) : res.status >= 200 && res.status < 300;
    if (!ok) {
      throw new AxiosError(
        `Request failed with status code ${res.status}`,
        res.status >= 500 ? 'ERR_BAD_RESPONSE' : 'ERR_BAD_REQUEST',
        config,
        {},
        response,
      );
    }
    return response;
  };

  axios.defaults.adapter = adapter;
  return net;
}

// ---------------------------------------------------------------------------
// Synthetic CareLink fixtures
// ---------------------------------------------------------------------------

export const SSO_HOST = 'carelink-login.minimed.eu';
export const TOKEN_URL = `https://${SSO_HOST}/oauth/token`;
export const CLIENT_ID = 'synthetic-client-id';
export const DISCOVERY_EU = 'https://clcloud.minimed.eu/connect/carepartner/v13/discover/android/3.6';
export const DISCOVERY_US = 'https://clcloud.minimed.com/connect/carepartner/v13/discover/android/3.6';
export const SSO_CONFIG_URL = 'https://clcloud.minimed.eu/connect/carepartner/v13/sso/config';
export const BLE_ENDPOINT = 'https://clcloud.minimed.eu/connect/carepartner/v11/display/message';

/** A JWT-shaped string with an exp claim. Signature is meaningless. */
export function fakeJwt(expSecondsFromNow: number, marker: string): string {
  const b64 = (o: unknown) => Buffer.from(JSON.stringify(o)).toString('base64url');
  return `${b64({ alg: 'none' })}.${b64({ exp: Math.floor(Date.now() / 1000) + expSecondsFromNow, m: marker })}.sig${marker}`;
}

export function makeSession(opts: { marker?: string; expired?: boolean } = {}): MedtronicSession {
  const m = opts.marker ?? 'A';
  return {
    access_token: fakeJwt(opts.expired ? -60 : 3600, `access${m}`),
    refresh_token: `synthetic-refresh-${m}-0000000000`,
    client_id: CLIENT_ID,
    token_url: TOKEN_URL,
    scope: 'openid profile offline_access',
    audience: 'synthetic-audience',
  };
}

export function discoveryResponse(): MockResponse {
  return {
    status: 200,
    data: {
      CP: [
        { region: 'EU', UseSSOConfiguration: 'Auth0SSOConfiguration', Auth0SSOConfiguration: SSO_CONFIG_URL },
        { region: 'US', UseSSOConfiguration: 'Auth0SSOConfiguration', Auth0SSOConfiguration: SSO_CONFIG_URL.replace('.eu', '.com') },
      ],
    },
  };
}

export function ssoConfigResponse(host = SSO_HOST): MockResponse {
  return {
    status: 200,
    data: {
      server: { hostname: host, port: 443 },
      client: {
        client_id: CLIENT_ID,
        scope: 'openid profile offline_access',
        audience: 'synthetic-audience',
        redirect_uri: 'com.medtronic.carepartner:/sso',
      },
      system_endpoints: { authorization_endpoint_path: '/authorize', token_endpoint_path: '/oauth/token' },
    },
  };
}

/** Pump-local wall-clock string with no zone, as CareLink sends it. */
function pumpLocal(epochMs: number, offsetMs: number): string {
  return new Date(epochMs + offsetMs).toISOString().slice(0, 19);
}

export interface SgSpec {
  minutesAgo: number;
  sg: number;
}

/**
 * Build a synthetic 780G-style payload. `pumpOffsetMinutes` is the pump's
 * local-time offset from UTC (e.g. +180 for UTC+3). Values are invented.
 */
export function careLinkData(opts: {
  serverNow: number;
  pumpOffsetMinutes?: number;
  sgs: SgSpec[];
  trend?: string;
  lastUpdateMinutesAgo?: number;
  bgUnits?: string;
}): Record<string, unknown> {
  const off = (opts.pumpOffsetMinutes ?? 0) * 60_000;
  const sgs = [...opts.sgs]
    .sort((a, b) => b.minutesAgo - a.minutesAgo) // CareLink sends oldest first
    .map((s) => ({
      sg: s.sg,
      datetime: pumpLocal(opts.serverNow - s.minutesAgo * 60_000, off),
      version: 1,
      timeChange: false,
      kind: 'SG',
    }));
  return {
    sgs,
    lastSGTrend: opts.trend ?? 'NONE',
    currentServerTime: opts.serverNow,
    sMedicalDeviceTime: pumpLocal(opts.serverNow, off),
    lastMedicalDeviceDataUpdateServerTime: opts.serverNow - (opts.lastUpdateMinutesAgo ?? 1) * 60_000,
    medicalDeviceFamily: 'NGP',
    deviceFamily: 'NGP_BLE',
    medicalDeviceBatteryLevelPercent: 80,
    conduitBatteryLevel: 90,
    sensorState: 'NO_ERROR_MESSAGE',
    ...(opts.bgUnits ? { bgunits: opts.bgUnits } : {}),
  };
}

/**
 * A CareLink patient account: /users/me -> monitor/data (BLE) ->
 * country settings -> BLE POST. `dataFor(token)` returns the payload for the
 * presented bearer token, so concurrent users can be told apart.
 */
export function careLinkPatientRoutes(dataFor: (bearer: string) => MockResponse): MockHandler {
  return (req) => {
    const bearer = (req.headers['authorization'] ?? '').replace(/^Bearer /, '');
    if (req.url.endsWith('/patient/users/me')) return { status: 200, data: { role: 'PATIENT' } };
    if (req.url.endsWith('/patient/monitor/data')) return { status: 200, data: { deviceFamily: 'NGP_BLE' } };
    if (req.url.includes('/patient/countries/settings')) {
      return { status: 200, data: { blePereodicDataEndpoint: BLE_ENDPOINT } };
    }
    if (req.method === 'POST' && req.url === BLE_ENDPOINT) return dataFor(bearer);
    return undefined;
  };
}

export function combine(...handlers: MockHandler[]): MockHandler {
  return (req) => {
    for (const h of handlers) {
      const r = h(req);
      if (r) return r;
    }
    return undefined;
  };
}

// ---------------------------------------------------------------------------
// Bridge under test
// ---------------------------------------------------------------------------

export interface RunningBridge {
  url: string;
  logs: string[];
  close(): Promise<void>;
}

export async function startBridge(configOverrides: Record<string, string> = {}): Promise<RunningBridge> {
  const config = testConfig(configOverrides);
  const logs: string[] = [];
  const server = createBridgeServer(config, {
    logger: new BridgeLogger((line) => logs.push(line)),
    service: new CareLinkService({ deadlineMs: config.upstreamDeadlineMs }),
  });
  await new Promise<void>((resolve) => server.listen(0, '127.0.0.1', resolve));
  const { port } = server.address() as AddressInfo;
  return {
    url: `http://127.0.0.1:${port}`,
    logs,
    close: () => new Promise<void>((resolve) => { server.closeAllConnections(); server.close(() => resolve()); }),
  };
}

export interface CallResult {
  status: number;
  json: any;
  text: string;
  headers: http.IncomingHttpHeaders;
}

/** Raw HTTP call (node:http, so it bypasses the axios mock). */
export function call(
  base: string,
  path: string,
  opts: { method?: string; body?: string | object; secret?: string | null; contentType?: string; headers?: Record<string, string> } = {},
): Promise<CallResult> {
  const body = opts.body === undefined ? '' : typeof opts.body === 'string' ? opts.body : JSON.stringify(opts.body);
  const headers: Record<string, string> = {
    'content-type': opts.contentType ?? 'application/json',
    ...(opts.secret === null ? {} : { 'x-bridge-token': opts.secret ?? TEST_SECRET }),
    ...(opts.headers ?? {}),
  };
  if (body) headers['content-length'] = String(Buffer.byteLength(body));
  return new Promise((resolve, reject) => {
    const req = http.request(base + path, { method: opts.method ?? 'POST', headers }, (res) => {
      const chunks: Buffer[] = [];
      res.on('data', (c: Buffer) => chunks.push(c));
      res.on('end', () => {
        const text = Buffer.concat(chunks).toString('utf8');
        let json: unknown;
        try { json = JSON.parse(text); } catch { json = undefined; }
        resolve({ status: res.statusCode ?? 0, json, text, headers: res.headers });
      });
    });
    req.on('error', reject);
    if (body) req.write(body);
    req.end();
  });
}

/** Capture everything written to stdout/stderr/console during `fn`. */
export async function captureOutput<T>(fn: () => Promise<T>): Promise<{ result: T; output: string }> {
  const chunks: string[] = [];
  const origOut = process.stdout.write.bind(process.stdout);
  const origErr = process.stderr.write.bind(process.stderr);
  const origConsole = { log: console.log, warn: console.warn, error: console.error, info: console.info, debug: console.debug };
  const grab = (...args: unknown[]) => { chunks.push(args.map((a) => (typeof a === 'string' ? a : JSON.stringify(a))).join(' ')); };
  (process.stdout as any).write = (c: unknown) => { chunks.push(String(c)); return true; };
  (process.stderr as any).write = (c: unknown) => { chunks.push(String(c)); return true; };
  console.log = grab; console.warn = grab; console.error = grab; console.info = grab; console.debug = grab;
  try {
    const result = await fn();
    return { result, output: chunks.join('\n') };
  } finally {
    (process.stdout as any).write = origOut;
    (process.stderr as any).write = origErr;
    Object.assign(console, origConsole);
  }
}

export const VALID_CHALLENGE = 'E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM'; // RFC 7636 appendix B example
export const VALID_VERIFIER = 'dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk';  // RFC 7636 appendix B example
export const VALID_STATE = 'synthetic-state-abcdefghijklmnop';
