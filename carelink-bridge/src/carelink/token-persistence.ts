/**
 * Token persistence contract for the CareLink client.
 *
 * The client refreshes OAuth tokens on its own schedule and must persist the
 * result. Previously it did that by writing a file path it was handed, which
 * meant any session store had to be a real filesystem — an encrypted store
 * could never satisfy it.
 *
 * This interface inverts that: the client asks the application to load, save
 * or discard, and has no idea where the bytes live. A single instance is bound
 * to exactly ONE user, so a refresh for user A cannot address user B's slot.
 */
import type { MedtronicSession } from './types.js';

export interface TokenPersistence {
  /** Current session, or null when none is stored. */
  load(): Promise<MedtronicSession | null>;

  /** Persist a refreshed session. Must be atomic from a reader's perspective. */
  save(session: MedtronicSession): Promise<void>;

  /**
   * Drop the stored session — the refresh token was rejected permanently and
   * only a human re-login can recover. Must be idempotent.
   */
  discard(): Promise<void>;
}
