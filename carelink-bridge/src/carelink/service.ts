/**
 * CareLinkService — every CareLink operation the bridge performs.
 *
 * Adapted from RepoCare-Medtronic `carelink-client.ts`
 * (MedtronicCareLinkAdapter). The proven retrieval path is unchanged: the
 * vendored CareLinkClient is built with the account username, an empty
 * password and a TokenPersistence; `fetch()` refreshes if needed, retrieves,
 * and the vendored `transform` + RepoCare `mapEntries` normalize the result.
 *
 * What changed is WHERE the session comes from and goes to. The standalone
 * loaded it from a per-user file store; here the caller sends it in, it lives
 * in a RequestScopedTokenPersistence for the duration of one call, and any
 * refreshed session is returned to the caller. The service holds no per-user
 * fields at all — one instance safely serves concurrent requests for
 * different users.
 */
import { CareLinkClient } from '../vendor/carelink/client.js';
import { refreshToken } from '../vendor/carelink/token.js';
import { isPermanentRefreshFailure } from '../vendor/refresh-failure.js';
import { transform } from '../vendor/transform/index.js';
import * as vendorLogger from '../vendor/logger.js';
import { mapEntries } from './mapper.js';
import {
  type ClassifiedError,
  MedtronicError,
  MedtronicErrorCode,
  classifyError,
} from './errors.js';
import { buildAuthorizeUrl, exchangeCodeForSession, resolveAuth0Config, CARELINK_REDIRECT_SCHEME } from './oauth.js';
import { RequestScopedTokenPersistence } from './request-scoped-persistence.js';
import type { CareLinkContext, CareLinkRegion, MedtronicSession, RepoCareReading } from './types.js';

/** Matches the vendored transform's own staleness cut-off. */
const STALE_DATA_THRESHOLD_MS = 20 * 60 * 1000;

export interface SyncInput {
  username: string;
  session: MedtronicSession;
  context: CareLinkContext;
  sgvLimit: number;
}

export interface SyncResult {
  readings: RepoCareReading[];
  /** Present only when the tokens were refreshed during this call. */
  session: MedtronicSession | null;
  sessionRefreshed: boolean;
  deviceFamily: string | null;
  sensorState: string | null;
  /** When CareLink last heard from the pump (ISO 8601), if reported. */
  lastDeviceUpdateAt: string | null;
  /**
   * True when CareLink's data is older than 20 minutes. The vendored
   * transform then returns no readings, so an empty list must not be read
   * as "fresh but empty".
   */
  upstreamStale: boolean;
}

/**
 * A classified failure that may still carry a refreshed session.
 *
 * A refresh can succeed and the data call then fail. CareLink may rotate the
 * refresh token, so dropping the new session would strand the user; the
 * caller must persist `session` even though the call failed.
 */
export class CareLinkOperationError extends Error {
  constructor(
    public readonly classified: ClassifiedError,
    public readonly session: MedtronicSession | null,
  ) {
    super(classified.message);
    this.name = 'CareLinkOperationError';
  }
}

export interface CareLinkServiceOptions {
  /** Hard ceiling on one sync/refresh, including vendored retries. */
  deadlineMs: number;
}

export class CareLinkService {
  constructor(private readonly options: CareLinkServiceOptions) {
    // The vendored verbose logger prints patient ids and account usernames.
    // It stays OFF in the bridge, unconditionally; there is no toggle.
    vendorLogger.setVerbose(false);
  }

  async authorizeUrl(input: { region: CareLinkRegion; challenge: string; state: string }): Promise<{
    authorizeUrl: string;
    redirectScheme: string;
  }> {
    try {
      const resolved = await this.withDeadline(resolveAuth0Config(input.region));
      return {
        authorizeUrl: buildAuthorizeUrl(resolved, input.challenge, input.state),
        redirectScheme: CARELINK_REDIRECT_SCHEME,
      };
    } catch (err) {
      throw new CareLinkOperationError(classifyError(err), null);
    }
  }

  async exchange(input: { region: CareLinkRegion; code: string; verifier: string }): Promise<MedtronicSession> {
    try {
      const resolved = await this.withDeadline(resolveAuth0Config(input.region));
      return await this.withDeadline(exchangeCodeForSession(resolved, input.code, input.verifier));
    } catch (err) {
      throw new CareLinkOperationError(classifyError(err), null);
    }
  }

  /** Unconditional refresh, using the vendored refresh routine. */
  async refresh(input: { session: MedtronicSession }): Promise<MedtronicSession> {
    try {
      // The vendored refresh mutates its argument; give it a private copy.
      const refreshed = await this.withDeadline(refreshToken({ ...input.session }));
      if (!refreshed.access_token || typeof refreshed.access_token !== 'string') {
        throw new MedtronicError(MedtronicErrorCode.BAD_RESPONSE);
      }
      return { ...refreshed };
    } catch (err) {
      const classified = isPermanentRefreshFailure(err)
        ? classifyError(new MedtronicError(MedtronicErrorCode.REAUTH_REQUIRED))
        : classifyError(err);
      throw new CareLinkOperationError(classified, null);
    }
  }

  async sync(input: SyncInput): Promise<SyncResult> {
    const tokens = new RequestScopedTokenPersistence(input.session);

    const client = new CareLinkClient({
      // CareLink's BLE endpoint requires the account username in every request
      // body and /users/me does not always report it. Spring stores it at
      // onboarding and sends it on every sync.
      username: input.username,
      // The password is NEVER supplied (unchanged from the standalone): the
      // client can therefore only refresh tokens, never attempt a login that
      // would spend one of the account's limited CareLink login attempts.
      password: '',
      tokens,
      server: input.context.region,
      countryCode: input.context.countryCode,
      lang: input.context.lang,
    });

    let data;
    try {
      data = await this.withDeadline(client.fetch());
    } catch (err) {
      const classified = tokens.discarded
        ? classifyError(new MedtronicError(MedtronicErrorCode.REAUTH_REQUIRED))
        : classifyError(err);
      throw new CareLinkOperationError(classified, tokens.refreshed ? tokens.current() : null);
    }

    let readings: RepoCareReading[];
    let lastUpdate: number | null;
    let stale: boolean;
    try {
      if (!data || typeof data !== 'object') throw new MedtronicError(MedtronicErrorCode.BAD_RESPONSE);
      lastUpdate = finiteOrNull(data.lastMedicalDeviceDataUpdateServerTime);
      const serverNow = finiteOrNull(data.currentServerTime);
      stale = lastUpdate !== null && serverNow !== null && serverNow - lastUpdate > STALE_DATA_THRESHOLD_MS;
      const parsed = transform(data, input.sgvLimit);
      readings = mapEntries(parsed.entries ?? []);
    } catch {
      // Reached CareLink, payload unusable. Still hand back any new session.
      throw new CareLinkOperationError(
        classifyError(new MedtronicError(MedtronicErrorCode.BAD_RESPONSE)),
        tokens.refreshed ? tokens.current() : null,
      );
    }

    return {
      readings,
      session: tokens.refreshed ? tokens.current() : null,
      sessionRefreshed: tokens.refreshed,
      deviceFamily: stringOrNull(data.deviceFamily) ?? stringOrNull(data.medicalDeviceFamily),
      sensorState: stringOrNull(data.sensorState),
      lastDeviceUpdateAt: lastUpdate !== null ? new Date(lastUpdate).toISOString() : null,
      upstreamStale: stale,
    };
  }

  /**
   * Bound an upstream operation. The vendored client has its own per-request
   * timeout and bounded retries; this is the outer ceiling. On expiry the
   * caller gets NETWORK_ERROR; the abandoned promise is drained silently.
   */
  private withDeadline<T>(p: Promise<T>): Promise<T> {
    let timer: ReturnType<typeof setTimeout> | undefined;
    const deadline = new Promise<never>((_, reject) => {
      timer = setTimeout(
        () => reject(new MedtronicError(MedtronicErrorCode.NETWORK_ERROR)),
        this.options.deadlineMs,
      );
    });
    p.catch(() => { /* drained: a late failure must not become unhandled */ });
    return Promise.race([p, deadline]).finally(() => clearTimeout(timer));
  }
}

function finiteOrNull(v: unknown): number | null {
  return typeof v === 'number' && Number.isFinite(v) ? v : null;
}

function stringOrNull(v: unknown): string | null {
  return typeof v === 'string' && v.length > 0 ? v : null;
}
