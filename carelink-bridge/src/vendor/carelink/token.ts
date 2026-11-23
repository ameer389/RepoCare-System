// RepoCare bridge change: the upstream file-based helpers (loadLoginData,
// writeLoginDataAtomic, tightenLoginDataIfLoose) and the node:fs import were
// removed. The bridge is stateless — sessions arrive in the request body and
// leave in the response body; nothing is read from or written to disk.
// The refresh POST is now bounded by an explicit timeout.
import * as logger from '../logger.js';
import axios from 'axios';
import qs from 'qs';
import type { LoginData } from '../types/carelink.js';

/** Upper bound for one token-refresh round trip. */
export const REFRESH_TIMEOUT_MS = 15_000;

/**
 * Decodes the payload (claims) of a JWT access token without verifying its
 * signature — we only read claims we already trust the server for (exp,
 * token_details). Returns null for a malformed token.
 */
export function decodeTokenPayload(accessToken: string): Record<string, unknown> | null {
  try {
    const parts = accessToken.split('.');
    if (parts.length !== 3) return null;
    return JSON.parse(Buffer.from(parts[1], 'base64').toString('utf8'));
  } catch {
    return null;
  }
}

export function isTokenExpired(accessToken: string): boolean {
  const payload = decodeTokenPayload(accessToken);
  if (!payload || typeof payload.exp !== 'number') return true;

  // Expired if less than 10 minutes remaining — wide enough that a token
  // passing this check can't expire mid-fetch (matches the margin used by
  // carelink-python-client's reference implementation).
  return payload.exp * 1000 < Date.now() + 600 * 1000;
}

export async function refreshToken(loginData: LoginData): Promise<LoginData> {
  logger.info('Refreshing access token...', { component: 'token' });

  const resp = await axios.post(
    loginData.token_url,
    qs.stringify({
      grant_type: 'refresh_token',
      client_id: loginData.client_id,
      refresh_token: loginData.refresh_token,
    }),
    {
      headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
      timeout: REFRESH_TIMEOUT_MS,
      maxRedirects: 0,
    },
  );

  loginData.access_token = resp.data.access_token;
  if (resp.data.refresh_token) {
    loginData.refresh_token = resp.data.refresh_token;
  }

  logger.info('Token refreshed successfully', { component: 'token' });
  return loginData;
}
