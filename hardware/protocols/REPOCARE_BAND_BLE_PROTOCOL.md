# RepoCare Band V1 – BLE integration contract

This is the integration contract between the RepoCare Band firmware and the RepoCare-System Flutter app.

- **Source of truth:** the RepoCare Band V1 firmware in [`hardware/repocare-band/`](../repocare-band/README.md):
  [`PROTOCOL.md`](../repocare-band/PROTOCOL.md),
  [`firmware/RepoCareBand/src/ble/BandPacket.h`](../repocare-band/firmware/RepoCareBand/src/ble/BandPacket.h),
  [`firmware/RepoCareBand/src/ble/BandBle.cpp`](../repocare-band/firmware/RepoCareBand/src/ble/BandBle.cpp) and the
  reference decoder [`dashboard/js/packet.js`](../repocare-band/dashboard/js/packet.js). If this document and the
  firmware disagree, the firmware wins and this document must be updated.
- **Drift check:** `mobile-app/test/features/devices/data/repocare_band_firmware_parity_test.dart` reads the firmware
  headers and fails if the app's UUIDs, payload versions and sizes or Sleep / Wake bytes differ from them.
- **Firmware behaviour and algorithms are defined in `hardware/repocare-band/`.** Nothing here changes them.
- **Flutter implementation:** `mobile-app/lib/features/devices/data/repocare_band/repocare_band_protocol.dart`
  (decoders), `repocare_band_ble_service.dart` (native BLE), `presentation/controllers/repocare_band_controller.dart`
  (state, Sleep / Wake, uploads).

The upstream protocol is marked "draft, not frozen". The app rejects any payload version it does not know instead of
guessing at its layout.

## 1. Identifiers

| Item | Value |
|---|---|
| Advertised name | `RepoCare Band` |
| Primary service (advertised) | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c001` |
| Measurement – Read, Notify, 1 Hz, 20 B | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c002` |
| Diagnostics – Read, Notify, 1 Hz, 20 B | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c003` |
| Accepted IBIs – Read, Notify, ≤ 20 B | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c004` |
| Control – Write / Write Without Response, ≤ 8 B | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c005` |
| Device status – Read, Notify, 8 B | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c006` |
| Battery Service → Battery Level – Read, Notify, 1 B | `0x180F` → `0x2A19` |

- All values are little-endian.
- Every payload fits the default 23-byte ATT MTU; the app does not request a larger MTU.
- The GATT table is open: no bonding, no pairing in Android Settings.
- Required by the app: the primary service and Measurement (c002). Everything else is optional, as the firmware
  specifies (older firmware has no c005, c006 or Battery Service).

## 2. Connection flow (Flutter)

1. Bluetooth permission (Android 12+: `BLUETOOTH_SCAN` with `neverForLocation`, `BLUETOOTH_CONNECT`;
   Android ≤ 11: `ACCESS_FINE_LOCATION` and Location services on). iOS: `NSBluetoothAlwaysUsageDescription`.
2. Scan filtered by the primary service UUID (results also accepted by the advertised name), 12 s timeout.
3. Connect directly (no system pairing), discover services, validate c002.
4. Subscribe to every notifying characteristic that is present (c002, c003, c004, c006, Battery Level). c004 is
   ignored, and Battery Level is ignored whenever c006 is present.
5. Initial reads in the firmware dashboard's order: diagnostics, **device status first** (so a sleeping band is never
   shown with stale values), then measurement.
6. Register the band with the backend (section 10), then display live values.

Unexpected link loss: up to 3 automatic reconnect attempts (after 2 s, 5 s, 10 s), then "Connection lost" with a
manual Connect button. An explicit Disconnect is always respected (no reconnect). Permission, Bluetooth-off and
unsupported-device errors are never retried automatically.

## 3. Measurement – c002 (version 2)

| Byte | Type | Field |
|---|---|---|
| 0 | u8 | version = 2 (v1 packets from old firmware are rejected) |
| 1 | u8 | flags: b0 HR · b1 SpO2 estimate · b2 skin temperature · b3 reserved · b4 PRV valid · b5 MAX30102 present · b6 AS6221 present · b7 IMU present |
| 2 | u8 | status: b0–2 PpgState · b3 motion · b4 session active · b5 session restarted by motion · b6 PRV from 120 s window (final) · b7 PRV held |
| 3 | u8 | signal quality 0–100 |
| 4–5 | u16 | heart rate ×10 BPM |
| 6–7 | u16 | SpO2 estimate ×10 % |
| 8–9 | i16 | wrist skin temperature ×100 °C |
| 10 | u8 | HR confidence: 0 none · 1 low · 2 medium · 3 high |
| 11–12 | u16 | autocorrelation rhythm ×10 BPM (0 = unavailable; diagnostic only) |
| 13 | u8 | PRV valid-beat coverage % (60 s window) |
| 14–15 | u16 | PRV (RMSSD) ×10 ms |
| 16 | u8 | session seconds (still and settled; saturates at 255) |
| 17 | u8 | low nibble PpgReason · high nibble Spo2Reason |
| 18–19 | u16 | sequence |

- A value whose flag bit is 0 is sent as 0 and is shown as **unavailable**, never as a number.
- PpgState: 0 SENSOR_MISSING · 1 NO_CONTACT · 2 SETTLING · 3 MEASURING · 4 VALID.
- PpgReason: 0 OK · 1 SENSOR_MISSING · 2 NO_CONTACT · 3 SETTLING · 4 SAMPLE_LOSS · 5 MOTION · 6 SATURATED ·
  7 LOW_PERFUSION · 8 INSUFFICIENT_BEATS · 9 POOR_COVERAGE · 10 RHYTHM_MISMATCH.
- Spo2Reason: 0 OK · 1 NEEDS_VALID_HR · 2 INSUFFICIENT_BEATS · 3 LOW_CORRELATION · 4 UNSTABLE_RATIO ·
  5 OUT_OF_CURVE_RANGE.
- There is no steps field: steps are not a V1 metric.
- The initial read and the first notification can carry the same packet; the app drops a repeated sequence.

## 4. Diagnostics – c003 (version 1) and band identity

| Byte | Type | Field |
|---|---|---|
| 0 | u8 | version = 1 |
| 1 | u8 | TempState: 0 SENSOR_MISSING · 1 OUT_OF_RANGE · 2 STABILIZING · 3 VALID · 4 DEVICE_HEAT |
| 2–5 | u32 | uptime, s |
| 6–7 | u16 | boot ID (random per boot) |
| 8–9 | u16 | SpO2 median R ×10000 (0 = none) |
| 10 | u8 | PRV rejected-beat % |
| 11 | u8 | SpO2 clean beats in window |
| 12–14 | u24 | IR DC (raw counts) |
| 15–16 | u16 | perfusion index ×1000 (%) |
| 17 | u8 | motion RMS(\|a\| − 1 g), 2 mg per LSB |
| 18 | u8 | SpO2 curve version |
| 19 | u8 | Red/IR correlation ×100 |

Skin temperature is real once TempState is STABILIZING or VALID; it is treated as stable only when VALID.

**Identity in V1:** the band exposes **no serial number** (no Device Information Service, no `0x2A25`) and its boot ID
is a **u16 in c003**, not a u32 in the measurement packet. See section 8.

## 5. Accepted IBIs – c004

`[u8 batch seq][u8 n][n × u16]`, n ≤ 9. Bits 0–14 are the IBI ×10 ms, bit 15 means "contiguous with the previous
accepted beat". The app decodes it for completeness but does not use it: PRV (RMSSD) is computed on the band.

## 6. Sequence and timestamps

- The measurement sequence is a u16 that wraps; gaps are counted as missed packets (technical details only).
- The band has **no wall clock**. Every reading's `recordedAt` is the phone's receive time.

## 7. Control – c005 and Device status – c006

Control: write one byte, `0x01` = SLEEP, `0x02` = WAKE (the app uses these compact commands; the firmware also accepts
ASCII `SLEEP` / `WAKE` for manual testing). Any other value is rejected (c006 flag b2) and changes nothing.
SLEEP while sleeping and WAKE while awake are accepted no-ops.

Device status (version 1):

| Byte | Type | Field |
|---|---|---|
| 0 | u8 | version = 1 |
| 1 | u8 | power state: 0 awake · 1 sleeping |
| 2 | u8 | flags: b0 battery available · b1 charging · b2 last control write rejected |
| 3 | u8 | battery % estimate 0–100 (0 when unavailable) |
| 4–5 | u16 | battery voltage, mV (0 when unavailable) |
| 6 | u8 | control command counter (increments on every c005 write, wraps) |
| 7 | u8 | reserved |

- **Acknowledgement:** every control write increments the counter and notifies c006. The app keeps "Going to sleep…" /
  "Waking…" until the counter changes (a periodic battery notification with the old counter is not an ack). Without an
  ack within 3 s it re-reads c006; if the state still did not change it reports "not confirmed" and restores the
  previous state.
- **Sleep is a software standby, not power-off.** BLE stays connected. The band publishes one all-invalid c002 packet
  (with one c003 carrying only TempState, uptime, boot ID and curve version) and stops c002/c003/c004 notifications.
  The app clears all live values, keeps the battery visible and shows
  "Sleeping".
- **Wake:** after the ack the app shows "Waking…" until the first real c002 packet arrives (timeout 8 s, then a
  warning). The band restarts a fresh fingertip session (NO_CONTACT → SETTLING → …), PRV/stress timing from 0 and skin
  temperature STABILIZING again.
- **Battery:** an estimate from LiPo terminal voltage (not a fuel gauge), smoothed, changing at most every 20 s. With
  b0 = 0 the app shows "Battery unavailable", never 0 %. While charging the estimate reads high. Battery Level `0x2A19`
  carries the same percentage while the battery is available (it has no "unavailable" value: it reads 0 at boot and
  keeps its last value afterwards) and is only used when c006 is absent.

## 8. clientReadingId and resend/ACK – mismatch with V1 firmware

`shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md` describes a Band key
`{serial}-{bootId}-{sequence}` with a 16-hex-character serial from the Device Information Service (`0x2A25`), a
u32 boot ID carried in the measurement packet, and a Band that **resends buffered results until the phone sends a BLE
`ACK`**. **RepoCare Band V1 firmware implements none of this:**

| Contract assumption | V1 firmware |
|---|---|
| Serial Number String `0x2A25` | Not exposed (no Device Information Service) |
| u32 boot ID in the measurement packet | u16 boot ID in diagnostics (c003) |
| Buffered results resent until ACK | Not implemented: live 1 Hz notifications only, no buffer, no ACK characteristic |

Safest compatible V1 path, implemented by the app:

- `clientReadingId` is **omitted** (it is optional in the contract). The app does not fabricate a serial or widen the
  boot ID.
- Because the backend cannot de-duplicate without it, the app **never resends** a failed submission; a reading whose
  upload fails is reported in the UI and dropped. The persistence policy (section 9) already limits uploads to
  meaningful readings, so a lost reading is replaced by the next one.
- If a future firmware adds a stable serial (e.g. DIS `0x2A25`) and a u32 boot ID per result, the app can build the
  documented key and enable safe retries without a backend change.

## 9. Persistence policy (what reaches the backend)

The live screen updates at 1 Hz; uploads are deliberately sparse:

| Metric | Reading type / unit | Uploaded when | At most |
|---|---|---|---|
| Heart rate | `heartRate` / `bpm` | PpgState VALID, HR confidence ≥ medium, no motion | 1 per minute |
| SpO2 estimate | `spo2` / `percent` | PpgState VALID, no motion | 1 per minute |
| Wrist skin temperature | `bodyTemperature` / `celsius` | TempState VALID (not while stabilizing) | 1 per 5 minutes |
| Stress estimate | `stressLevel` / `score` (0–100) | first stable (120 s window) result of a check, or the final result of a check that never became stable | 1 per check |

- Source is always `FLUTTER_BLE`. Flutter never sends a quality value; the backend validates, normalizes and assigns
  quality (for example, wrist skin temperature below 30 °C is stored as `SUSPECT` by the backend's range rule).
- Nothing is uploaded while sleeping, before the band is registered, or in the emulator demo mode.

## 10. Device registration

After a validated BLE connection the app calls `GET /api/v1/devices`. If the user has no `REPOCARE_BAND` /
`FLUTTER_BLE` record it calls `POST /api/v1/devices/register` with
`{"deviceName":"RepoCare Band","deviceType":"REPOCARE_BAND","connectionSource":"FLUTTER_BLE","gatewayId":null}`.
A `409` (already registered) is not an error: the existing record is fetched and used. A registration failure does
not break the BLE connection; it is retried at most once per minute and no readings are stored until it succeeds.

## 11. Stress Estimate (computed on the phone)

Experimental, non-medical, not validated: a physiological stress/arousal estimate relative to the user's own
baseline, never a diagnosis. The app ports [`hardware/repocare-band/dashboard/js/stress.js`](../repocare-band/dashboard/js/stress.js):

- Calibration (once): ~120 s still with the fingertip on the sensor; at the first valid final 120 s window with ≥ 10
  valid HR samples, the resting RMSSD and mean HR become the personal baseline (stored per account in secure storage).
- Check: ≥ 60 s of clean, still signal; `S = 0.7·(−zR) + 0.3·zHR`, `zR = (ln RMSSD − ln RMSSD_base)/0.25`,
  `zHR = (HR − HR_base)/5`. S < 0.5 Low, S < 1.5 Moderate, else High; score `round(clamp((S+1)/3·100, 0, 100))`.
- Motion is a gate only (unavailable while moving). Skin temperature has no weight.
- Two deliberate differences from `stress.js`, both safety fixes: **Recalibrate** also ends a check that is in
  progress (`stress.js` keeps it and then reads the cleared baseline), and an RMSSD of 0 is treated as unavailable
  (`ln 0` is undefined).

## 12. Emulator demo transport

`flutter run --dart-define=REPOCARE_BAND_DEMO=true` replaces the BLE transport with a simulated band that emits
packets built by a byte-exact mirror of the firmware encoders, so the same decoders and state machine run. It is
labelled "Demo band" in the UI, with a "Simulated" tag on every value, keeps its stress baseline in memory only, and
never registers or uploads to the backend. Without the flag the app always uses real BLE, and release builds ignore
the flag.
