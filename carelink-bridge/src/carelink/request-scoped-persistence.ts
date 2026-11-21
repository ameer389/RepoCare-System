/**
 * The bridge's only TokenPersistence implementation: in memory, for ONE
 * request, for ONE session.
 *
 * This replaces the standalone's SessionStoreTokenPersistence + file store.
 * The vendored CareLink client still asks to load/save/discard exactly as
 * before, but here those calls only update a private copy of the session the
 * caller sent. The object is created per request and garbage-collected with
 * it, so no session can outlive the call or leak into another user's request.
 *
 * Spring learns what happened through the response:
 *  - `refreshed`  -> the client obtained new tokens; `current()` must be
 *                    persisted by the caller (refresh tokens may rotate).
 *  - `discarded`  -> CareLink permanently rejected the refresh token; only a
 *                    human re-login can recover.
 */
import type { TokenPersistence } from './token-persistence.js';
import type { MedtronicSession } from './types.js';

export class RequestScopedTokenPersistence implements TokenPersistence {
  private session: MedtronicSession | null;
  private refreshedFlag = false;
  private discardedFlag = false;

  constructor(initial: MedtronicSession) {
    // Defensive copy: the vendored refresh mutates the object it is given.
    this.session = { ...initial };
  }

  async load(): Promise<MedtronicSession | null> {
    // Hand out a copy so the vendored code can never mutate our record
    // without going through save().
    return this.session ? { ...this.session } : null;
  }

  async save(session: MedtronicSession): Promise<void> {
    this.session = { ...session };
    this.refreshedFlag = true;
  }

  async discard(): Promise<void> {
    this.session = null;
    this.discardedFlag = true;
  }

  get refreshed(): boolean {
    return this.refreshedFlag && !this.discardedFlag;
  }

  get discarded(): boolean {
    return this.discardedFlag;
  }

  /** The latest session, or null once discarded. */
  current(): MedtronicSession | null {
    return this.session ? { ...this.session } : null;
  }
}
