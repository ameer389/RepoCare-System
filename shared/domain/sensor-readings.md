# Sensor Readings and Device Integration Domain Design

## Status

The read APIs, Flutter BLE submission (`POST /api/v1/sensor-readings`, with validation, unit normalization, and backend quality), and device registration (`POST /api/v1/devices/register`) are `IMPLEMENTED`. Processed daily points for Trends are `IMPLEMENTED`, computed on read. Device unlink is `CONTRACTED / NOT YET IMPLEMENTED`. Gateway ingestion is `FUTURE / OPTIONAL`.

## Current hardware

The selected RepoCare Band hardware is:

- Seeed Studio XIAO nRF52840 Sense controller with BLE;
- ProtoCentral Pulse 3+ / MAX30102 for heart rate and SpO2;
- ProtoCentral AS6221 for wrist body/skin temperature;
- DRV2605L and a 3V vibration motor for haptic capability.

The current device may be represented as `REPOCARE_BAND`. Do not infer support for IMU metrics, microphone/audio, PRV, or RMSSD solely from controller capability. Haptic output is a hardware capability, but a backend haptic-command API and alert-to-band vibration workflow are future scope.

## Primary v1 flow

```text
RepoCare Band / sensor
    -> BLE
Flutter
    -> authenticated backend API
Backend validation and normalization
    -> processed backend storage
Latest / History / Trends / Alerts / Health Summary / AI context
```

Flutter transports readings and displays backend DTOs. It is not the source of truth for validation, normalization, quality, ownership, Health Score, Alerts, or Trends.

Raspberry Pi or gateway ingestion remains an optional alternative for compatibility and future prototypes. It is not the primary RepoCare Band path.

## Ownership boundaries

Devices owns:

- device identity and user ownership;
- device type and connection source;
- status, battery, and last sync;
- registration, linking, and unlinking lifecycle.

Sensor Readings owns:

- measured values, units, and timestamps;
- validation and normalization;
- backend-owned quality;
- processed history and daily data required by downstream features.

Trends consumes processed daily points and must not clean raw BLE samples. Health Summary consumes lightweight processed summaries. Health Alerts may consume structured sensor/device facts. AI may consume backend-approved processed context only.

## Device types

Current and compatible values:

```text
REPOCARE_BAND
HEART_RATE_SENSOR
OXIMETER
GSR_STRESS_SENSOR
GLUCOSE_API_SOURCE
UNKNOWN_DEVICE
```

`REPOCARE_BAND` is the primary current device. `GSR_STRESS_SENSOR` remains optional/future because the purchased hardware does not include a GSR sensor. `GLUCOSE_API_SOURCE` is optional and external; the RepoCare Band does not produce glucose readings.

## Connection sources

```text
FLUTTER_BLE
RASPBERRY_PI_GATEWAY
EXTERNAL_API
MANUAL_TEST
UNKNOWN
```

`FLUTTER_BLE` is the primary v1 source. The other values remain for compatibility, testing, or optional future integrations.

## Device statuses

```text
CONNECTED
SYNCED
DISCONNECTED
LOW_BATTERY
UNKNOWN
```

Do not split this into additional connection/sync state machines in the current cleanup. Health Summary connected-device summaries reuse these values.

## Reading types and units

| Reading type | Normalized unit | Current source |
| --- | --- | --- |
| `heartRate` | `bpm` | RepoCare Band MAX30102 |
| `spo2` | `percent` | RepoCare Band MAX30102 |
| `bodyTemperature` | `celsius` | RepoCare Band AS6221 |
| `stressLevel` | `score` | Optional/future hardware source |
| `glucose` | `mg/dL` | Optional external source |

Glucose remains simply `glucose`; RepoCare must not infer fasting, post-meal, or random context.

## Reading quality

```text
VALID
SUSPECT
INVALID
UNKNOWN
```

Backend owns quality; Flutter never sends or overrides it. For readings submitted through `POST /api/v1/sensor-readings`, the backend assigns quality from these thresholds (bounds inclusive):

| Reading type | `VALID` range | Outside the range |
| --- | --- | --- |
| `heartRate` | 25–250 bpm | `SUSPECT` |
| `spo2` | 70–100 percent | `SUSPECT` |
| `bodyTemperature` | 30–43 celsius | `SUSPECT` |
| `stressLevel` | not evaluated | `UNKNOWN` |
| `glucose` | not evaluated | `UNKNOWN` |

`bodyTemperature` is wrist body/skin temperature from the band's AS6221 sensor, not core body temperature, which is why its `VALID` range is wider than a core-temperature range.

`SUSPECT` readings are still stored. A value that is not a finite number greater than zero is rejected with `422` and never stored, so the submission path does not assign `INVALID`. `INVALID` readings must not be used as valid Health Summary, Trends, Alert-rule, or AI evidence.

## Submission time window and duplicates

- `recordedAt` must be at most 5 minutes after the server time and at most 7 days before it; otherwise `422` (field `recordedAt`). Both limits are inclusive of the boundary.
- Duplicate detection is optional and keyed by the client: a submission with `clientReadingId` gets a deterministic reading id derived from `uid + readingType + clientReadingId`. A repeat returns `200` with the stored reading and writes nothing; without `clientReadingId` every submission is a new reading. The RepoCare Band key is `{serial}-{bootId}-{sequence}` (`shared/dto-specs/Sensor-Readings/SubmitSensorReadingRequest.md`). No query or composite index is involved: the check is a read of one document id inside the write transaction.

## Storage and downstream processing

Avoid retaining an unbounded raw BLE stream forever. Backend storage must retain processed data sufficient for Latest, History, Trends, Alerts, Health Summary, and AI context. The Trends daily aggregation is defined below; raw-reading retention and any stored-aggregate strategy remain implementation-time work.

For Trends v1, Sensor Readings supplies processed daily points using Asia/Riyadh calendar days, computed on read (no stored daily collection):

- Reading types: `heartRate`, `spo2`, and `bodyTemperature`.
- Only `VALID` readings with the type's normalized unit count; `SUSPECT`, `INVALID`, and `UNKNOWN` are excluded.
- The day is `recordedAt` converted to Asia/Riyadh. The daily value is the arithmetic mean of that day's eligible readings, rounded half-up to one decimal, in the normalized unit.
- Read window: the requested `from`/`to` days, or the 30 days ending on `to` (or today) when `from` is not given.
- At most 2,000 readings are read per type, newest first. When that cap is reached, the oldest day in the window may be incomplete, so it is dropped rather than averaged from partial data.

Trends consumes these points and must not invent its own aggregation. Stored daily aggregates and raw-reading retention remain open.

## Security and safety

- Flutter and hardware must not write directly to Firestore.
- Flutter must not access Firebase Storage for application data.
- Backend validates authenticated user and device ownership.
- Gateway tokens, device secrets, credentials, raw packets, and raw Firestore documents must not reach Flutter or AI.
- Sensor data is informational, not clinical-grade or emergency monitoring.
- RepoCare must not make insulin decisions from glucose data.

## Related contracts

```text
shared/api-contracts/devices.md
shared/api-contracts/sensor-readings.md
shared/api-contracts/hardware-ingestion.md
shared/domain/trends.md
shared/domain/health-summary.md
```

## Decision log

| Date | Decision | Reason |
|------|----------|--------|
| 2026-11-26 | Optional `clientReadingId` on `POST /api/v1/sensor-readings`; the reading id is derived from `uid + readingType + clientReadingId`; a repeat returns `200` with the stored reading. `readingType` is part of the key because one Band result carries several reading types under one `serial + bootId + sequence` (BLE protocol draft, section 12). | Review finding SD-1 (`docs/FEATURE_REVIEW_2026-11.md`): the Band resends a result until the phone ACKs it, so one lost response stored the same measurement twice. |
| 2026-11-26 | The `recordedAt` window (5 minutes ahead, 7 days old) is now stated in the contract and DTO spec. | Review finding SD-5: the rule was enforced and tested but not documented. |
