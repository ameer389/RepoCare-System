/**
 * Stable error categories for the Medtronic integration.
 *
 * Two reasons these exist rather than free-text strings: the connection row
 * stores a code that behaviour depends on, and an upstream message can carry
 * account or token material that must never be persisted or returned.
 *
 * The category decides what happens next, which is the part that matters:
 * a temporary fault should be retried with backoff, while a genuine
 * authentication failure must stop and wait for a human.
 */

export const MedtronicErrorCode = {
  /** No session stored for this user. Needs onboarding. */
  SESSION_MISSING: 'CARELINK_SESSION_MISSING',
  /** Session exists but is rejected/unrefreshable. Needs a human re-login. */
  REAUTH_REQUIRED: 'CARELINK_REAUTH_REQUIRED',
  /** Transient upstream fault. Retry later. */
  TEMPORARY_ERROR: 'CARELINK_TEMPORARY_ERROR',
  /** Upstream asked us to slow down. Retry later, more patiently. */
  RATE_LIMITED: 'CARELINK_RATE_LIMITED',
  /** Reached CareLink but could not make sense of the reply. */
  BAD_RESPONSE: 'CARELINK_BAD_RESPONSE',
  /** Could not reach CareLink at all. */
  NETWORK_ERROR: 'CARELINK_NETWORK_ERROR',
  /** A fault on our side, not CareLink's. */
  INTERNAL_ERROR: 'CARELINK_INTERNAL_ERROR',
  /**
   * Bridge addition: the authorization code (or its PKCE verifier) was
   * refused at exchange time — expired (codes live ~60 s), already used, or
   * the verifier does not match the challenge. Not retryable with the same
   * code; the human must sign in again.
   */
  AUTH_CODE_REJECTED: 'CARELINK_AUTH_CODE_REJECTED',
} as const;

export type MedtronicErrorCode =
  (typeof MedtronicErrorCode)[keyof typeof MedtronicErrorCode];

/**
 * Codes that mean only a human completing the CareLink login can recover.
 *
 * Kept deliberately small. Treating every 4xx as "re-authenticate" would push
 * users into a needless login for what may be a transient upstream fault — and
 * CareLink limits login attempts, so a wrong guess here has a real cost.
 */
const REAUTH_CODES: readonly MedtronicErrorCode[] = [
  MedtronicErrorCode.SESSION_MISSING,
  MedtronicErrorCode.REAUTH_REQUIRED,
];

/** Codes worth retrying automatically, with backoff. */
const RETRYABLE_CODES: readonly MedtronicErrorCode[] = [
  MedtronicErrorCode.TEMPORARY_ERROR,
  MedtronicErrorCode.RATE_LIMITED,
  MedtronicErrorCode.BAD_RESPONSE,
  MedtronicErrorCode.NETWORK_ERROR,
  MedtronicErrorCode.INTERNAL_ERROR,
];

export function requiresReauth(code: MedtronicErrorCode): boolean {
  return REAUTH_CODES.includes(code);
}

export function isRetryable(code: MedtronicErrorCode): boolean {
  return RETRYABLE_CODES.includes(code);
}

/** Rate limiting deserves a longer wait than an ordinary blip. */
export function backoffMultiplier(code: MedtronicErrorCode): number {
  return code === MedtronicErrorCode.RATE_LIMITED ? 2 : 1;
}

export interface ClassifiedError {
  code: MedtronicErrorCode;
  /** Safe to store and to return. Never contains upstream payload. */
  message: string;
}

/** Sanitized, human-readable text for each category. */
const SAFE_MESSAGES: Record<MedtronicErrorCode, string> = {
  [MedtronicErrorCode.SESSION_MISSING]: 'No CareLink session stored; connect Medtronic to continue',
  [MedtronicErrorCode.REAUTH_REQUIRED]: 'CareLink sign-in is no longer valid; reconnect Medtronic',
  [MedtronicErrorCode.TEMPORARY_ERROR]: 'CareLink is temporarily unavailable; will retry',
  [MedtronicErrorCode.RATE_LIMITED]: 'CareLink is rate limiting requests; will retry later',
  [MedtronicErrorCode.BAD_RESPONSE]: 'CareLink returned an unexpected response; will retry',
  [MedtronicErrorCode.NETWORK_ERROR]: 'Could not reach CareLink; will retry',
  [MedtronicErrorCode.INTERNAL_ERROR]: 'RepoCare could not complete the sync; will retry',
  [MedtronicErrorCode.AUTH_CODE_REJECTED]:
    'CareLink rejected the authorization code; sign in to Medtronic again',
};

export function safeMessageFor(code: MedtronicErrorCode): string {
  return SAFE_MESSAGES[code];
}

/** An error already carrying its category. */
export class MedtronicError extends Error {
  constructor(
    public readonly code: MedtronicErrorCode,
    message?: string,
  ) {
    super(message ?? safeMessageFor(code));
    this.name = 'MedtronicError';
  }
}

interface HttpLike {
  response?: { status?: number };
  status?: number;
  code?: string;
  message?: string;
}

/**
 * Classify an unknown thrown value.
 *
 * Deliberately conservative about `REAUTH_REQUIRED`: only 401/403 and explicit
 * invalid-grant signals qualify. A 400 can mean a malformed request or a
 * transient upstream quirk — the original PoC saw HTTP 400 from a *missing
 * username*, which is not an authentication failure at all.
 */
export function classifyError(err: unknown): ClassifiedError {
  if (err instanceof MedtronicError) {
    return { code: err.code, message: safeMessageFor(err.code) };
  }

  const e = (err ?? {}) as HttpLike;
  const status = e.response?.status ?? e.status;
  const raw = `${e.code ?? ''} ${e.message ?? ''}`.toLowerCase();

  if (status === 429) return classified(MedtronicErrorCode.RATE_LIMITED);
  if (status === 401 || status === 403) return classified(MedtronicErrorCode.REAUTH_REQUIRED);
  if (/invalid_grant|invalid_client|refresh token/.test(raw)) {
    return classified(MedtronicErrorCode.REAUTH_REQUIRED);
  }

  if (typeof status === 'number' && status >= 500) {
    return classified(MedtronicErrorCode.TEMPORARY_ERROR);
  }
  // A 4xx that is not an auth signal: reached CareLink, reply unusable.
  if (typeof status === 'number' && status >= 400) {
    return classified(MedtronicErrorCode.BAD_RESPONSE);
  }

  // Bridge addition: axios reports its own timeout as ECONNABORTED /
  // "timeout of Nms exceeded"; both mean CareLink could not be reached in time.
  if (/econnrefused|enotfound|etimedout|econnaborted|timeout|econnreset|eai_again|network|socket/.test(raw)) {
    return classified(MedtronicErrorCode.NETWORK_ERROR);
  }

  // Bridge addition: the vendored client's own "reached CareLink but the
  // payload was unusable" failures, and a discovery config without Auth0.
  if (/endpoint|no linked patients|empty data|auth0 sso config/.test(raw)) {
    return classified(MedtronicErrorCode.BAD_RESPONSE);
  }

  return classified(MedtronicErrorCode.TEMPORARY_ERROR);
}

function classified(code: MedtronicErrorCode): ClassifiedError {
  return { code, message: safeMessageFor(code) };
}
