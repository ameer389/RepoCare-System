/**
 * Bridge-internal CareLink types.
 *
 * Adapted from RepoCare-Medtronic `session-store.ts` and `types.ts`. The
 * standalone's storage interfaces (MedtronicSessionStore, MedtronicProfile)
 * are deliberately NOT carried over: the bridge stores nothing. Spring Boot
 * owns the session at rest and hands it to the bridge on every call.
 */

/**
 * The COMPLETE CareLink OAuth session. Every field is required to refresh, so
 * Spring must persist the whole object (encrypted), never just one token.
 * Never logged.
 */
export interface MedtronicSession {
  access_token: string;
  refresh_token: string;
  /** Required: the client needs it to perform a token refresh. */
  client_id: string;
  /** Required: the endpoint the refresh is posted to. */
  token_url: string;
  scope?: string;
  audience?: string;
}

export type CareLinkRegion = 'EU' | 'US';

/** A single normalized glucose reading, source-agnostic. */
export interface RepoCareReading {
  /** Data origin. Always 'medtronic_carelink' for this bridge. */
  source: string;
  /** Sensor glucose in mg/dL (mmol/L payloads are converted upstream). */
  sgv: number;
  /**
   * Trend direction as reported by CareLink, or null when none was reported.
   * CareLink only reports a trend for the most recent reading; older readings
   * legitimately have none and must NOT be inferred.
   */
  direction: string | null;
  /** When the sensor recorded the reading (ISO 8601, UTC). */
  recordedAt: string;
  /** Stable identifier derived from the timestamp: `sg-<epoch ms>`. */
  sourceRecordId: string | null;
}

/** Per-call CareLink account context. Supplied by the caller, never stored. */
export interface CareLinkContext {
  region: CareLinkRegion;
  /** Lowercase ISO-3166 alpha-2, e.g. 'sa'. */
  countryCode: string;
  /** Lowercase language code, e.g. 'en'. */
  lang: string;
}
