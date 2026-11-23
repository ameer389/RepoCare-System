# Third-party notice — vendored CareLink client

Everything under `carelink-bridge/src/vendor/` is derived from
**carelink-bridge**, licensed under the MIT License (full text in
[`LICENSE`](LICENSE), copyright line reproduced verbatim from upstream).

| | |
|---|---|
| Upstream | `NovaLux12/carelink-bridge` — a community-maintained fork of `domien-f/carelink-bridge` |
| Pinned commit | `ca5e3819cbf288410fd556a2270076b5d9407483` |
| Upstream copyright | `Copyright (c) 2025 Domien` |
| Obtained via | RepoCare-Medtronic standalone, branch `feature/medtronic-standalone`, commit `472a4f2b47c2e389d9d8c44630e37f9424811ad7` |

## Modifications relative to upstream

Inherited from the RepoCare-Medtronic standalone (already present there):

- Nightscout upload and the Nightscout-driven main loop removed.
- Token persistence inverted behind a per-user `TokenPersistence` interface
  instead of a hard-coded `logindata.json` path.
- Discovery app-version pin (`android/3.6`) and named
  `NoAuth0SSOConfigurationError`; Windows-safe flags for the old file writer.

Added for the RepoCare CareLink Bridge:

- Removed the interactive/puppeteer CLI login (`login.ts`), the persistent
  circuit state file (`persistent-state.ts`), `filter.ts` and `types/config.ts`.
- `carelink/token.ts`: removed all file-based helpers; the refresh POST has an
  explicit timeout and no redirect following.
- `carelink/client.ts`: removed unused filesystem imports; `TokenPersistence`
  import path updated.

All other vendored logic (refresh, retry policy, BLE endpoint selection,
transform, pump time-offset handling, trend map) is unchanged.
