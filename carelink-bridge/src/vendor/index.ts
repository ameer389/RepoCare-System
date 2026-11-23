/**
 * Vendored from NovaLux12/carelink-bridge @ ca5e3819cbf288410fd556a2270076b5d9407483
 * (itself a fork of domien-f/carelink-bridge), MIT licensed — see ./LICENSE and
 * ./NOTICE.md. Copied from the verified RepoCare-Medtronic standalone
 * (feature/medtronic-standalone @ 472a4f2b), which carries the local fixes
 * recorded in that repository's docs/working-poc-baseline.md.
 *
 * The Nightscout upload module, the Nightscout-driven main loop, the
 * interactive/puppeteer CLI login and all file-based persistence have been
 * REMOVED. What remains is CareLink token refresh, retrieval and parsing.
 *
 * Note on naming: the parser still emits objects typed `NightscoutSGVEntry`.
 * That is a data shape, not a dependency -- nothing here contacts Nightscout.
 * The bridge normalizes these into RepoCare's own reading format.
 */
export { CareLinkClient } from './carelink/client.js';
export { transform } from './transform/index.js';
export * as logger from './logger.js';
export type { CareLinkData, LoginData } from './types/carelink.js';
export type { NightscoutSGVEntry, TransformResult } from './types/nightscout.js';
