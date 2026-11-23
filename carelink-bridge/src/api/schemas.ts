/**
 * Request schemas and hand-written validators for the internal API.
 *
 * No validation library is used: the surface is four small, flat objects and
 * a dependency-free validator keeps the bridge's supply chain minimal.
 *
 * Every validator is STRICT: unknown keys are rejected (a caller can never
 * smuggle e.g. a `password` field through), and issues name the offending
 * FIELD, never its value, so validation errors are safe to log and return.
 */
import type { CareLinkContext, CareLinkRegion, MedtronicSession } from '../carelink/types.js';

// --------------------------------------------------------------------------
// Request / response types (the contract in shared/api-contracts/carelink-bridge.md)
// --------------------------------------------------------------------------

export interface AuthorizeUrlRequest {
  challenge: string;
  state: string;
  region?: CareLinkRegion;
}

export interface ExchangeRequest {
  code: string;
  verifier: string;
  region?: CareLinkRegion;
}

export interface SyncRequest {
  username: string;
  session: MedtronicSession;
  region?: CareLinkRegion;
  countryCode?: string;
  lang?: string;
  sgvLimit?: number;
}

export interface RefreshRequest {
  session: MedtronicSession;
}

export type Validated<T> = { ok: true; value: T } | { ok: false; issues: string[] };

// --------------------------------------------------------------------------
// Formats
// --------------------------------------------------------------------------

/** RFC 7636: S256 challenge = BASE64URL(SHA256(verifier)) = exactly 43 chars. */
export const PKCE_CHALLENGE = /^[A-Za-z0-9_-]{43}$/;
/** RFC 7636 §4.1: 43–128 unreserved characters. */
export const PKCE_VERIFIER = /^[A-Za-z0-9\-._~]{43,128}$/;
/** Opaque, URL-safe, long enough to be unguessable. */
export const OAUTH_STATE = /^[A-Za-z0-9_-]{22,256}$/;
/** Visible ASCII, no whitespace. Auth0 codes are far shorter than the cap. */
export const AUTH_CODE = /^[\x21-\x7E]{1,2048}$/;
export const COUNTRY = /^[a-z]{2}$/;
export const LANG = /^[a-z]{2}$/;

export const MAX_TOKEN_LENGTH = 16 * 1024;
export const MAX_FIELD_LENGTH = 2048;
export const MAX_USERNAME_LENGTH = 254;
export const MAX_SGV_LIMIT = 288;

/** Keys that are never accepted anywhere, even as a mistake. */
const FORBIDDEN_KEYS = new Set(['password', 'careLinkPassword', 'carelinkPassword', 'idToken', 'firebaseToken']);

// --------------------------------------------------------------------------
// Helpers
// --------------------------------------------------------------------------

function isPlainObject(v: unknown): v is Record<string, unknown> {
  return typeof v === 'object' && v !== null && !Array.isArray(v);
}

function checkKeys(obj: Record<string, unknown>, allowed: readonly string[], path: string, issues: string[]): void {
  for (const key of Object.keys(obj)) {
    if (FORBIDDEN_KEYS.has(key)) {
      issues.push(`${path}${key}: is never accepted by the bridge`);
    } else if (!allowed.includes(key)) {
      issues.push(`${path}${key}: unknown field`);
    }
  }
}

function requireString(
  obj: Record<string, unknown>,
  key: string,
  issues: string[],
  opts: { pattern?: RegExp; maxLength?: number; path?: string } = {},
): string | undefined {
  const name = `${opts.path ?? ''}${key}`;
  const v = obj[key];
  if (v === undefined || v === null) {
    issues.push(`${name}: is required`);
    return undefined;
  }
  return checkString(v, name, issues, opts);
}

function optionalString(
  obj: Record<string, unknown>,
  key: string,
  issues: string[],
  opts: { pattern?: RegExp; maxLength?: number; path?: string } = {},
): string | undefined {
  const v = obj[key];
  if (v === undefined) return undefined;
  return checkString(v, `${opts.path ?? ''}${key}`, issues, opts);
}

function checkString(
  v: unknown,
  name: string,
  issues: string[],
  opts: { pattern?: RegExp; maxLength?: number },
): string | undefined {
  if (typeof v !== 'string') {
    issues.push(`${name}: must be a string`);
    return undefined;
  }
  if (v.length === 0) {
    issues.push(`${name}: must not be empty`);
    return undefined;
  }
  if (opts.maxLength !== undefined && v.length > opts.maxLength) {
    issues.push(`${name}: is too long`);
    return undefined;
  }
  if (opts.pattern && !opts.pattern.test(v)) {
    issues.push(`${name}: has an invalid format`);
    return undefined;
  }
  return v;
}

function optionalRegion(obj: Record<string, unknown>, issues: string[]): CareLinkRegion | undefined {
  const v = obj['region'];
  if (v === undefined) return undefined;
  if (v !== 'EU' && v !== 'US') {
    issues.push('region: must be "EU" or "US"');
    return undefined;
  }
  return v;
}

function done<T>(issues: string[], value: T): Validated<T> {
  return issues.length > 0 ? { ok: false, issues } : { ok: true, value };
}

// --------------------------------------------------------------------------
// Session
// --------------------------------------------------------------------------

/**
 * Validate the COMPLETE CareLink session.
 *
 * `token_url` is caller-supplied but the bridge will POST the refresh token
 * to it, so it must be https and on an allow-listed CareLink host. This stops
 * a compromised or buggy caller from turning the bridge into a token
 * exfiltration proxy.
 */
export function validateSession(
  v: unknown,
  tokenHostSuffixes: readonly string[],
  issues: string[],
  path = 'session.',
): MedtronicSession | undefined {
  if (!isPlainObject(v)) {
    issues.push(`${path.slice(0, -1)}: must be an object`);
    return undefined;
  }
  const before = issues.length;
  checkKeys(v, ['access_token', 'refresh_token', 'client_id', 'token_url', 'scope', 'audience'], path, issues);

  const access_token = requireString(v, 'access_token', issues, { maxLength: MAX_TOKEN_LENGTH, path });
  const refresh_token = requireString(v, 'refresh_token', issues, { maxLength: MAX_TOKEN_LENGTH, path });
  const client_id = requireString(v, 'client_id', issues, { maxLength: 256, path });
  const token_url = requireString(v, 'token_url', issues, { maxLength: MAX_FIELD_LENGTH, path });
  const scope = optionalString(v, 'scope', issues, { maxLength: MAX_FIELD_LENGTH, path });
  const audience = optionalString(v, 'audience', issues, { maxLength: MAX_FIELD_LENGTH, path });

  if (token_url !== undefined && !isAllowedTokenUrl(token_url, tokenHostSuffixes)) {
    issues.push(`${path}token_url: must be an https URL on an allowed CareLink host`);
  }

  if (issues.length > before) return undefined;
  return {
    access_token: access_token!,
    refresh_token: refresh_token!,
    client_id: client_id!,
    token_url: token_url!,
    ...(scope !== undefined ? { scope } : {}),
    ...(audience !== undefined ? { audience } : {}),
  };
}

export function isAllowedTokenUrl(raw: string, suffixes: readonly string[]): boolean {
  let url: URL;
  try {
    url = new URL(raw);
  } catch {
    return false;
  }
  if (url.protocol !== 'https:') return false;
  if (url.username || url.password) return false;
  const host = url.hostname.toLowerCase();
  return suffixes.some((s) => host === s || host.endsWith('.' + s));
}

// --------------------------------------------------------------------------
// Endpoint validators
// --------------------------------------------------------------------------

export function validateAuthorizeUrl(body: unknown): Validated<AuthorizeUrlRequest> {
  const issues: string[] = [];
  if (!isPlainObject(body)) return { ok: false, issues: ['body: must be a JSON object'] };
  checkKeys(body, ['challenge', 'state', 'region'], '', issues);
  const challenge = requireString(body, 'challenge', issues, { pattern: PKCE_CHALLENGE });
  const state = requireString(body, 'state', issues, { pattern: OAUTH_STATE });
  const region = optionalRegion(body, issues);
  return done(issues, { challenge: challenge!, state: state!, ...(region ? { region } : {}) });
}

export function validateExchange(body: unknown): Validated<ExchangeRequest> {
  const issues: string[] = [];
  if (!isPlainObject(body)) return { ok: false, issues: ['body: must be a JSON object'] };
  checkKeys(body, ['code', 'verifier', 'region'], '', issues);
  const code = requireString(body, 'code', issues, { pattern: AUTH_CODE });
  const verifier = requireString(body, 'verifier', issues, { pattern: PKCE_VERIFIER });
  const region = optionalRegion(body, issues);
  return done(issues, { code: code!, verifier: verifier!, ...(region ? { region } : {}) });
}

export function validateSync(body: unknown, tokenHostSuffixes: readonly string[]): Validated<SyncRequest> {
  const issues: string[] = [];
  if (!isPlainObject(body)) return { ok: false, issues: ['body: must be a JSON object'] };
  checkKeys(body, ['username', 'session', 'region', 'countryCode', 'lang', 'sgvLimit'], '', issues);

  const username = requireString(body, 'username', issues, { maxLength: MAX_USERNAME_LENGTH });
  if (username !== undefined && (username.trim() !== username || /[\x00-\x1F\x7F]/.test(username))) {
    issues.push('username: must not contain control characters or surrounding whitespace');
  }

  let session: MedtronicSession | undefined;
  if (body['session'] === undefined) issues.push('session: is required');
  else session = validateSession(body['session'], tokenHostSuffixes, issues);

  const region = optionalRegion(body, issues);
  const countryCode = optionalString(body, 'countryCode', issues, { pattern: COUNTRY });
  const lang = optionalString(body, 'lang', issues, { pattern: LANG });

  let sgvLimit: number | undefined;
  if (body['sgvLimit'] !== undefined) {
    const n = body['sgvLimit'];
    if (typeof n !== 'number' || !Number.isInteger(n) || n < 1 || n > MAX_SGV_LIMIT) {
      issues.push(`sgvLimit: must be an integer between 1 and ${MAX_SGV_LIMIT}`);
    } else {
      sgvLimit = n;
    }
  }

  return done(issues, {
    username: username!,
    session: session!,
    ...(region ? { region } : {}),
    ...(countryCode ? { countryCode } : {}),
    ...(lang ? { lang } : {}),
    ...(sgvLimit !== undefined ? { sgvLimit } : {}),
  });
}

export function validateRefresh(body: unknown, tokenHostSuffixes: readonly string[]): Validated<RefreshRequest> {
  const issues: string[] = [];
  if (!isPlainObject(body)) return { ok: false, issues: ['body: must be a JSON object'] };
  checkKeys(body, ['session'], '', issues);
  let session: MedtronicSession | undefined;
  if (body['session'] === undefined) issues.push('session: is required');
  else session = validateSession(body['session'], tokenHostSuffixes, issues);
  return done(issues, { session: session! });
}

/** Resolve per-request account context against process defaults. */
export function resolveContext(
  req: { region?: CareLinkRegion; countryCode?: string; lang?: string },
  defaults: CareLinkContext,
): CareLinkContext {
  return {
    region: req.region ?? defaults.region,
    countryCode: req.countryCode ?? defaults.countryCode,
    lang: req.lang ?? defaults.lang,
  };
}
