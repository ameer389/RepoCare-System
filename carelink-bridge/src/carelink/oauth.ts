/**
 * CareLink OAuth2 + PKCE primitives.
 *
 * Adapted from RepoCare-Medtronic `src/integrations/medtronic/carelink-oauth.ts`
 * (verified against a real account: emulator login -> code exchange -> 288
 * readings). The discovery call, the authorize-URL parameters and the
 * token-exchange form are unchanged. Differences, all deliberate:
 *
 *  - The bridge does NOT generate PKCE pairs or OAuth state. Spring Boot
 *    generates and persists both (single-use, hashed `oauthStates`), and
 *    passes the bridge only the challenge (for the URL) or the verifier (for
 *    the exchange). `createPkcePair`/`createState` were removed so the bridge
 *    cannot become a second source of truth.
 *  - Every upstream call has an explicit timeout and follows no redirects.
 *  - Exchange failures are classified (MedtronicError) instead of a free-text
 *    message, and never carry the code, verifier or provider body.
 *
 * RepoCare never sees the password: the human types it into Medtronic's own
 * page. Nothing here submits credentials.
 */
import axios from 'axios';
import qs from 'qs';
import { selectAuth0ConfigUrl } from '../vendor/login-errors.js';
import { DISCOVERY_APP_VERSION, buildDiscoveryUrl } from '../vendor/discovery.js';
import type { Auth0SSOConfig, DiscoverResponse } from '../vendor/types/carelink.js';
import { MedtronicError, MedtronicErrorCode, classifyError } from './errors.js';
import type { CareLinkRegion, MedtronicSession } from './types.js';

/** The redirect Medtronic's app registers. No browser can open it — that is the point. */
export const CARELINK_REDIRECT_SCHEME = 'com.medtronic.carepartner';

/** Upper bound for each discovery / SSO-config / token round trip. */
export const OAUTH_HTTP_TIMEOUT_MS = 15_000;

const HTTP_OPTS = { timeout: OAUTH_HTTP_TIMEOUT_MS, maxRedirects: 0 } as const;

export interface ResolvedAuth0 {
  ssoConfig: Auth0SSOConfig;
  baseUrl: string;
}

/**
 * Discover the Auth0 configuration for a region.
 *
 * The app-version string is load-bearing: only the 3.6/3.7/3.8 family returns
 * an Auth0 SSO config (see vendor/discovery.ts).
 */
export async function resolveAuth0Config(region: CareLinkRegion): Promise<ResolvedAuth0> {
  const isUS = region === 'US';
  const discovery = await axios.get<DiscoverResponse>(buildDiscoveryUrl(isUS), HTTP_OPTS);
  const regionKey = isUS ? 'us' : 'eu';
  const cp = discovery.data?.CP?.find((c) => c.region?.toLowerCase() === regionKey);
  if (!cp) throw new MedtronicError(MedtronicErrorCode.BAD_RESPONSE);

  const ssoUrl = selectAuth0ConfigUrl(cp, { region: regionKey, appVersion: DISCOVERY_APP_VERSION });
  const ssoConfig = (await axios.get<Auth0SSOConfig>(ssoUrl, HTTP_OPTS)).data;
  if (
    !ssoConfig?.server?.hostname ||
    !ssoConfig.client?.client_id ||
    !ssoConfig.system_endpoints?.authorization_endpoint_path ||
    !ssoConfig.system_endpoints?.token_endpoint_path
  ) {
    throw new MedtronicError(MedtronicErrorCode.BAD_RESPONSE);
  }

  let baseUrl = 'https://' + ssoConfig.server.hostname;
  if (ssoConfig.server.port && ssoConfig.server.port !== 443) baseUrl += ':' + ssoConfig.server.port;
  if (ssoConfig.server.prefix) baseUrl += '/' + ssoConfig.server.prefix;

  return { ssoConfig, baseUrl };
}

/** Unchanged from the standalone: S256 challenge + caller state. */
export function buildAuthorizeUrl(
  resolved: ResolvedAuth0,
  challenge: string,
  state: string,
): string {
  const { ssoConfig, baseUrl } = resolved;
  const client = ssoConfig.client;
  return (
    baseUrl +
    ssoConfig.system_endpoints.authorization_endpoint_path +
    '?' +
    qs.stringify({
      client_id: client.client_id,
      response_type: 'code',
      scope: client.scope,
      audience: client.audience,
      redirect_uri: client.redirect_uri,
      code_challenge: challenge,
      code_challenge_method: 'S256',
      state,
    })
  );
}

/**
 * Exchange an authorization code for the complete CareLink session.
 *
 * The code and verifier are arguments only: never logged, stored or echoed.
 * On failure the provider message is dropped — it can echo the code back.
 */
export async function exchangeCodeForSession(
  resolved: ResolvedAuth0,
  code: string,
  verifier: string,
): Promise<MedtronicSession> {
  const { ssoConfig, baseUrl } = resolved;
  const client = ssoConfig.client;
  const tokenUrl = baseUrl + ssoConfig.system_endpoints.token_endpoint_path;

  let resp;
  try {
    resp = await axios.post(
      tokenUrl,
      qs.stringify({
        grant_type: 'authorization_code',
        client_id: client.client_id,
        code,
        redirect_uri: client.redirect_uri,
        code_verifier: verifier,
      }),
      { ...HTTP_OPTS, headers: { 'Content-Type': 'application/x-www-form-urlencoded' } },
    );
  } catch (err) {
    throw classifyExchangeError(err);
  }

  const data = (resp.data ?? {}) as Record<string, unknown>;
  if (typeof data['access_token'] !== 'string' || typeof data['refresh_token'] !== 'string' ||
      !data['access_token'] || !data['refresh_token']) {
    throw new MedtronicError(MedtronicErrorCode.BAD_RESPONSE);
  }

  return {
    access_token: data['access_token'],
    refresh_token: data['refresh_token'],
    client_id: client.client_id,
    token_url: tokenUrl,
    ...(data['scope'] ? { scope: String(data['scope']) } : { scope: client.scope }),
    ...(client.audience ? { audience: client.audience } : {}),
  };
}

/**
 * At the token endpoint, HTTP 400/401/403 (typically `invalid_grant`) means
 * the code is expired, reused, or the verifier does not match: a new login is
 * needed, and retrying the same code is pointless. Everything else (5xx, 429,
 * transport) keeps the general classification.
 */
function classifyExchangeError(err: unknown): MedtronicError {
  const status = (err as { response?: { status?: number } })?.response?.status;
  if (status === 400 || status === 401 || status === 403) {
    return new MedtronicError(MedtronicErrorCode.AUTH_CODE_REJECTED);
  }
  return new MedtronicError(classifyError(err).code);
}

export interface RedirectFacts {
  code: string;
  state: string | null;
}

/**
 * Pull the code and state out of a captured custom-scheme redirect.
 *
 * Unchanged from the standalone. Not exposed over HTTP in Milestone 1: it is
 * kept for the Milestone 7 emulator onboarding adapter, which captures
 * `com.medtronic.carepartner:/sso?code=...&state=...` over CDP.
 */
export function parseRedirect(url: string): RedirectFacts | null {
  if (!url.startsWith(CARELINK_REDIRECT_SCHEME)) return null;
  try {
    const parsed = new URL(url.replace(`${CARELINK_REDIRECT_SCHEME}:`, 'https://placeholder'));
    const code = parsed.searchParams.get('code');
    if (!code) return null;
    return { code, state: parsed.searchParams.get('state') };
  } catch {
    return null;
  }
}
