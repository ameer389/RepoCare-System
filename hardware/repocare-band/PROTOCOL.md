# RepoCare Band V1 – BLE protocol (draft, not frozen)

> The layout may still change after the firmware compiles and the real-hardware tests confirm which fields are needed.

| Item | Value |
|---|---|
| Device name | `RepoCare Band` |
| Service | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c001` |
| Measurement (Read, Notify, 1 Hz, 20 B) | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c002` |
| Diagnostics (Read, Notify, 1 Hz, 20 B) | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c003` |
| Accepted IBIs (Read, Notify, ≤ 20 B) | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c004` |
| Control (Write / Write Without Response, ≤ 8 B) | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c005` |
| Device status (Read, Notify, 8 B) | `de0cb4d0-0e8f-4bc7-91ad-7ff07c46c006` |
| Standard Battery Service → Battery Level (Read, Notify, 1 B, 0–100 %) | `0x180F` → `0x2A19` |

c005, c006 and the Battery Service were added for battery status and Sleep / Wake. c002–c004 are unchanged.
Clients must treat the new characteristics as optional, because older firmware does not have them.

All values are little-endian. Every payload fits the default 23-byte ATT MTU, so no MTU negotiation is needed.

The band has **no wall clock**. It sends a sequence number, its uptime and a random per-boot ID.
The receiver adds a timestamp to every packet when it arrives.

## Measurement – c002 (version 2)

Version 2 removes steps, which are no longer a V1 metric. The freed bytes now carry HR confidence and the
autocorrelation rhythm BPM. A dashboard or app expecting v1 rejects v2 packets explicitly instead of misreading them.

| Byte | Type | Field |
|---|---|---|
| 0 | u8 | version = 2 |
| 1 | u8 | flags: b0 HR · b1 SpO2 estimate · b2 skin-temp reading · b3 reserved (0) · b4 PRV valid · b5 MAX30102 present · b6 AS6221 present · b7 IMU present |
| 2 | u8 | status: b0-2 PpgState · b3 motion · b4 session active · b5 session restarted by motion · b6 PRV from the 120 s window (final) · b7 PRV held (last valid 60 s value) |
| 3 | u8 | signal quality 0–100 (includes HR-method agreement) |
| 4–5 | u16 | heart rate ×10 BPM |
| 6–7 | u16 | SpO2 estimate ×10 % |
| 8–9 | i16 | wrist skin temperature ×100 °C |
| 10 | u8 | HR confidence: 0 none · 1 low · 2 medium · 3 high |
| 11–12 | u16 | autocorrelation rhythm ×10 BPM (0 = unavailable). Diagnostic only, not a user metric |
| 13 | u8 | PRV valid-beat coverage % (60 s window) |
| 14–15 | u16 | PRV (RMSSD) ×10 ms |
| 16 | u8 | session seconds (still and settled; stops at 255) |
| 17 | u8 | low nibble PpgReason · high nibble Spo2Reason |
| 18–19 | u16 | sequence |

If a field's flag bit is 0, the field is sent as `0` and must be shown as **unavailable**, never as a number.

- **PpgState:** 0 SENSOR_MISSING · 1 NO_CONTACT · 2 SETTLING · 3 MEASURING · 4 VALID
- **PpgReason:** 0 OK · 1 SENSOR_MISSING · 2 NO_CONTACT · 3 SETTLING · 4 SAMPLE_LOSS · 5 MOTION · 6 SATURATED · 7 LOW_PERFUSION · 8 INSUFFICIENT_BEATS · 9 POOR_COVERAGE · 10 RHYTHM_MISMATCH
- **Spo2Reason:** 0 OK · 1 NEEDS_VALID_HR · 2 INSUFFICIENT_BEATS · 3 LOW_CORRELATION · 4 UNSTABLE_RATIO · 5 OUT_OF_CURVE_RANGE

## Diagnostics – c003

| Byte | Type | Field |
|---|---|---|
| 0 | u8 | version = 1 |
| 1 | u8 | TempState: 0 SENSOR_MISSING · 1 OUT_OF_RANGE · 2 STABILIZING · 3 VALID · 4 DEVICE_HEAT |
| 2–5 | u32 | uptime, s |
| 6–7 | u16 | boot ID (random per boot) |
| 8–9 | u16 | SpO2 median R ×10000 (0 = none). The raw ratio, so calibration can change on the phone side |
| 10 | u8 | PRV rejected-beat % |
| 11 | u8 | SpO2 clean beats in window |
| 12–14 | u24 | IR DC (raw counts). Use it to tune the contact threshold |
| 15–16 | u16 | perfusion index ×1000 (%) |
| 17 | u8 | motion RMS(\|a\| − 1 g), 2 mg per LSB |
| 18 | u8 | SpO2 curve version |
| 19 | u8 | Red/IR correlation ×100 |

The skin-temperature value in c002 is real and in range when `TempState` is STABILIZING or VALID.
Treat it as stable only when the state is VALID.

## Accepted IBIs – c004

`[u8 batch seq][u8 n][n × u16]`, with n ≤ 9. In each u16, bits 0–14 are the IBI ×10 ms and bit 15 means
"contiguous with the previous accepted beat".
The band sends only accepted, clean intervals, timed at the maximum upstroke slope. Missing beats are not interpolated.

## Control – c005 (Sleep / Wake)

Write one byte: `0x01` = SLEEP, `0x02` = WAKE. For manual testing from a generic BLE app, the ASCII words
`SLEEP` / `WAKE` are also accepted (case-insensitive; trailing CR/LF ignored). Any other value is rejected
(c006 flag b2) and changes nothing.

- SLEEP while sleeping and WAKE while awake are accepted no-ops.
- Every write is acknowledged: the band increments the c006 command counter and notifies c006.
- **Sleep is a software standby, not power-off.** BLE stays connectable and advertising, so WAKE can always be sent.
  A reset or power cycle always boots awake.

**Entering standby:**
- The MAX30102 goes into shutdown (LEDs off) and the IMU accelerometer is powered down.
- PPG, HR, SpO2, PRV and temperature processing stop, and the PRV session ends.
- The band publishes **one** c002 packet with every value flag cleared, then stops the 1 Hz c002/c003/c004
  notifications. A later read of c002 therefore never returns pre-sleep values.
- The loop idles at 10 Hz (RTOS sleep), only to service BLE and the battery monitor.

**Wake:**
- The MAX30102 is reset and fully reconfigured, and the IMU is re-initialised.
- A fresh fingertip session starts: NO_CONTACT → SETTLING → …, with all normal quality gates. PRV and stress
  timing start from 0.
- Skin temperature restarts its filter and shows STABILIZING again (the band may have moved).
- 1 Hz packets resume immediately.

## Device status – c006 (version 1)

| Byte | Type | Field |
|---|---|---|
| 0 | u8 | version = 1 |
| 1 | u8 | power state: 0 awake · 1 sleeping |
| 2 | u8 | flags: b0 battery available · b1 charging (BQ25101 ~CHG) · b2 last control write rejected |
| 3 | u8 | battery % estimate 0–100 (0 when unavailable) |
| 4–5 | u16 | battery voltage, mV (0 when unavailable) |
| 6 | u8 | control command counter (increments on every c005 write, wraps) |
| 7 | u8 | reserved (0) |

c006 is notified on every control write and whenever the battery estimate changes (at most every 20 s).
Read it after connecting to learn the real power state, for example after a page reload.

**Battery:**
- The percentage is an **estimate from LiPo terminal voltage**, not a fuel gauge.
- Voltage is read from the XIAO divider (VBAT – 1 MΩ – P0.31/AIN7 – 510 kΩ – P0.14 held LOW) with the internal
  2.4 V ADC range. Each sample averages 16 conversions. Samples are taken every 5 s and EMA-smoothed
  (time constant ≈ 40 s); the published value changes at most every 20 s.
- Single-cell curve with linear interpolation between these points:

  | V | 4.20 | 4.15 | 4.10 | 4.05 | 4.00 | 3.95 | 3.90 | 3.85 | 3.80 | 3.75 | 3.70 | 3.65 | 3.60 | 3.50 | 3.40 | 3.30 |
  |---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
  | % | 100 | 95 | 90 | 85 | 79 | 72 | 64 | 55 | 45 | 33 | 22 | 14 | 8 | 4 | 1 | 0 |

- Readings outside 2.5–4.5 V are treated as unavailable. Availability expires after 60 s with no plausible reading.
- With USB connected the charger holds VBAT near 4.2 V, so the estimate reads high while charging (flag b1).
- The standard Battery Level (0x2A19) carries the same percentage. It is only updated when a reading is available.

## Done on the phone/app, not on the band

- Timestamps.
- **Stress Estimate** (experimental, non-medical, not validated; see [dashboard/js/stress.js](dashboard/js/stress.js)):
  - **Calibration (once):** sit still with the fingertip on the sensor for about 120 s. When the band reports a
    valid 120 s window (status b6), the resting RMSSD and the mean resting HR are stored as a provisional
    personal baseline.
  - The baseline is saved at the first packet with a valid final 120 s window, once the session has at least
    10 valid HR samples of any confidence. Skin temperature is not required.
  - **Stress check:** at least 60 s of clean, still signal. This can be the same session continuing after the
    calibration, or any later session. The PRV (RMSSD) the band publishes after those 60 s, and the HR measured since
    the check started, are compared with the baseline.
  - `S = 0.7·(−zR) + 0.3·zHR`:
    - `zR = (ln RMSSD − ln RMSSD_base) / 0.25`
    - `zHR = (HR − HR_base) / 5 BPM`
    - The scales are provisional, because a single calibration session gives no spread to estimate.
  - Output is Low / Moderate / High, using the **heuristic, non-validated V1 thresholds**
    S < 0.5 Low, S < 1.5 Moderate, otherwise High. A 0–100 score is secondary. No population RMSSD cut-offs are used.
  - States: Measuring · Calibrating · Available · Unavailable. IMU motion is a gate only, so stress is unavailable
    while moving. Skin temperature has weight 0. LF/HF is not used.
- **PRV windows (on the band):**
  - RMSSD uses a rolling 60 s window, updated every 30 s. From 120 s on, the 120 s window is preferred.
  - If the 120 s window fails a gate, the current 60 s window is used. If that also fails, the last valid
    60 s value is held for up to 60 s (status b7).
  - Gates: ≥ 90 % beat coverage and ≤ 10 % rejected beats. Motion restarts the window.

## Dart decode sketch (measurement)

```dart
Map<String, Object?> decodeMeasurement(List<int> v) {
  final b = ByteData.sublistView(Uint8List.fromList(v));
  if (b.lengthInBytes < 20 || b.getUint8(0) != 2) throw const FormatException('bad packet');
  final f = b.getUint8(1), s = b.getUint8(2), r = b.getUint8(17);
  bool has(int bit) => f & bit != 0;
  final rhythm = b.getUint16(11, Endian.little);
  return {
    'hr':    has(1)  ? b.getUint16(4, Endian.little) / 10 : null,
    'hrConfidence': b.getUint8(10),            // 0 none, 1 low, 2 medium, 3 high
    'rhythmBpm': rhythm == 0 ? null : rhythm / 10,
    'spo2Estimate': has(2) ? b.getUint16(6, Endian.little) / 10 : null,
    'tempC': has(4)  ? b.getInt16(8, Endian.little) / 100 : null,
    'rmssd': has(16) ? b.getUint16(14, Endian.little) / 10 : null,
    'prvFinal': has(16) && s & 64 != 0, 'prvHeld': has(16) && s & 128 != 0,
    'coveragePct': b.getUint8(13), 'sessionSec': b.getUint8(16),
    'ppgState': s & 0x07, 'motion': s & 8 != 0,
    'sessionActive': s & 16 != 0, 'motionRestarted': s & 32 != 0,
    'quality': b.getUint8(3), 'ppgReason': r & 0x0F, 'spo2Reason': r >> 4,
    'seq': b.getUint16(18, Endian.little),
    'receivedAt': DateTime.now(),
  };
}
```
