/**
 * Service-to-service authentication: a shared secret in `X-Bridge-Token`.
 *
 * The bridge never accepts or verifies Firebase ID tokens; Spring Boot is the
 * only caller and authenticates with this secret.
 */
import crypto from 'node:crypto';

export const BRIDGE_TOKEN_HEADER = 'x-bridge-token';

/**
 * Constant-time comparison. Both sides are hashed first so the comparison
 * is over equal-length buffers and leaks neither content nor length.
 */
export function secretMatches(presented: string | string[] | undefined, expected: string): boolean {
  if (typeof presented !== 'string' || presented.length === 0 || expected.length === 0) return false;
  const a = crypto.createHash('sha256').update(presented, 'utf8').digest();
  const b = crypto.createHash('sha256').update(expected, 'utf8').digest();
  return crypto.timingSafeEqual(a, b);
}
