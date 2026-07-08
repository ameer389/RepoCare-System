# Sensor Readings And Device Integration Domain Design

---

# Document Information

## Purpose

This document defines the domain design for sensor readings, connected devices, and hardware integration in RepoCare.

It explains how sensor data enters the system, what device types are supported, how readings are treated, what responsibilities belong to Flutter, Backend, AI, and Hardware teams, and what safety boundaries must be respected.

This document does not define API endpoints, DTO shapes, Flutter UI implementation, hardware firmware, or backend code.

---

## Scope

This document covers:

- Supported device and reading concepts
- Raspberry Pi / gateway-based integration
- Optional Flutter BLE integration
- Optional glucose API source
- Device ownership and pairing boundaries
- Sensor reading ingestion
- Data normalization
- Near-real-time sync behavior
- Health Summary integration
- Health Alerts integration
- AI RAG integration
- Safety and non-clinical boundaries

---

## Related Documents

```text
docs/ARCHITECTURE.md
docs/FIREBASE_STRUCTURE.md
docs/API_STRUCTURE.md
shared/domain/health-summary.md
shared/api-contracts/alerts.md
shared/api-contracts/devices.md
shared/api-contracts/sensor-readings.md
shared/api-contracts/hardware-ingestion.md
```

---

# Overview

RepoCare supports external health-related sensors and wearable data sources to improve health awareness.

Sensor readings may include heart rate, oxygen saturation, stress-related readings, and optional glucose data from an external API source.

The primary integration path for the prototype is through a Raspberry Pi or gateway layer.

The gateway collects or receives readings from devices and sends structured reading payloads to the Spring Boot backend.

Flutter displays connected devices, latest readings, simple history, sync status, and related alerts.

Flutter must not perform medical interpretation, sensor normalization, health scoring, or alert generation.

Sensor data in RepoCare is informational only.

RepoCare does not provide clinical-grade monitoring, emergency detection, diagnosis, treatment, or real-time medical supervision.

---

# Final Integration Decisions

The following decisions are fixed for the current prototype.

| Decision Area | Selected Direction |
|--------------|-------------------|
| Primary integration path | Sensor or device source → Raspberry Pi / Gateway → Backend |
| Secondary integration path | Flutter BLE may be supported conceptually for compatible devices |
| Reading behavior | Near-real-time synced readings |
| Flutter role | Pair, sync, display, and call backend APIs |
| Backend role | Validate, normalize, store, summarize, and generate alerts |
| AI role | Use processed summaries only |
| Hardware role | Collect readings and send structured payloads |
| Glucose support | Optional external API source, not required for every user |
| Clinical monitoring | Not supported |
| Emergency detection | Not supported |

---

# Primary Data Flow

The main prototype data flow is:

```text
Sensor / Device Source
    ↓
Raspberry Pi / Gateway
    ↓
Backend Hardware Ingestion API
    ↓
Backend Validation And Normalization
    ↓
Firestore sensorReadings
    ↓
Health Summary / Health Alerts / AI Context
    ↓
Flutter Display
```

This flow is the official primary direction for hardware integration.

---

# Secondary Flutter BLE Flow

Flutter BLE may be supported for compatible devices.

This path is optional and secondary.

```text
BLE Sensor
    ↓
Flutter BLE Layer
    ↓
Backend Sensor Reading API
    ↓
Backend Validation And Normalization
    ↓
Firestore sensorReadings
    ↓
Health Summary / Health Alerts / AI Context
```

Rules:

- Flutter may scan and pair supported BLE devices.
- Flutter may send received readings to the backend.
- Flutter must not normalize readings as the source of truth.
- Flutter must not generate health alerts.
- Flutter must not calculate health score.
- Flutter must not perform medical interpretation.

---

# Glucose API Source

Glucose data is treated differently from simple sensors.

In the prototype, glucose may come from an external API source such as a glucose-capable device, pump ecosystem, or future integration.

Glucose is optional.

Not every user is expected to have a glucose device or pump.

Rules:

- Glucose data may be supported through an external API source.
- Glucose integration must remain optional.
- The system must work normally without glucose data.
- Glucose readings must be clearly marked by source.
- Glucose values are informational only.
- Glucose data must not be used for emergency decisions.
- Provider-specific glucose API details must not be hardcoded into shared contracts.

---

# Supported Device Types

Initial supported device/source types:

```text
HEART_RATE_SENSOR
OXIMETER
GSR_STRESS_SENSOR
GLUCOSE_API_SOURCE
UNKNOWN_DEVICE
```

## Device Type Meaning

| Device Type | Meaning |
|------------|---------|
| HEART_RATE_SENSOR | Device that provides heart rate readings. |
| OXIMETER | Device that provides oxygen saturation readings. |
| GSR_STRESS_SENSOR | Device that provides skin conductance or stress-related readings. |
| GLUCOSE_API_SOURCE | External glucose data source accessed through API integration. |
| UNKNOWN_DEVICE | Device type is not recognized or not yet classified. |

---

# Supported Reading Types

Initial supported reading types:

```text
heartRate
spo2
stressLevel
glucose
```

## Reading Type Meaning

| Reading Type | Example Unit | Source |
|-------------|--------------|--------|
| heartRate | bpm | Heart rate sensor |
| spo2 | percent | Oximeter |
| stressLevel | score or raw unit | GSR stress sensor |
| glucose | mg/dL | External glucose API source |

Notes:

- `stressLevel` may be derived from GSR readings by backend normalization.
- Raw hardware-specific values should not be exposed directly to Flutter unless explicitly needed.
- Backend should provide user-friendly normalized values where possible.
- Reading types may expand in future versions.

---

# Device Concept

A device represents a physical sensor, wearable, gateway-connected source, or external API source that can provide readings.

A device is not the same as a reading.

## Device Examples

- Oximeter sensor
- Heart rate sensor
- GSR stress sensor
- Raspberry Pi gateway device
- External glucose API source

## Device Responsibilities

A device record may describe:

- Device identity
- Device type
- Display name
- Connection source
- Ownership
- Last sync time
- Current status
- Battery state when available
- Gateway relationship when available

---

# Sensor Reading Concept

A sensor reading represents one measured or synchronized value from a device or external source.

A reading is a data point.

A device may produce many readings over time.

## Reading Examples

```json
{
  "deviceId": "dev_001",
  "readingType": "heartRate",
  "value": 78,
  "unit": "bpm",
  "recordedAt": "2026-07-04T12:00:00Z"
}
```

```json
{
  "deviceId": "dev_002",
  "readingType": "spo2",
  "value": 97,
  "unit": "percent",
  "recordedAt": "2026-07-04T12:01:00Z"
}
```

```json
{
  "deviceId": "glucose_api_001",
  "readingType": "glucose",
  "value": 112,
  "unit": "mg/dL",
  "recordedAt": "2026-07-04T08:30:00Z"
}
```

---

# Device Status Values

Allowed device status values:

```text
CONNECTED
SYNCED
DISCONNECTED
LOW_BATTERY
UNKNOWN
```

## Status Meaning

| Status | Meaning |
|--------|---------|
| CONNECTED | Device is currently connected or available. |
| SYNCED | Device or source has synced recently. |
| DISCONNECTED | Device is not currently connected. |
| LOW_BATTERY | Device reported low battery. |
| UNKNOWN | Device status cannot be determined. |

---

# Reading Quality Values

Allowed reading quality values:

```text
VALID
SUSPECT
INVALID
UNKNOWN
```

## Quality Meaning

| Quality | Meaning |
|---------|---------|
| VALID | Reading passed backend validation. |
| SUSPECT | Reading may be unusual or low confidence but is still stored. |
| INVALID | Reading failed validation and should not be used for summaries. |
| UNKNOWN | Reading quality could not be determined. |

Backend owns quality evaluation.

Flutter must not assign reading quality.

---

# Source Values

Sensor readings may come from different sources.

Allowed source values:

```text
RASPBERRY_PI_GATEWAY
FLUTTER_BLE
EXTERNAL_API
MANUAL_TEST
UNKNOWN
```

## Source Meaning

| Source | Meaning |
|--------|---------|
| RASPBERRY_PI_GATEWAY | Reading came from Raspberry Pi or gateway ingestion. |
| FLUTTER_BLE | Reading came from Flutter BLE communication. |
| EXTERNAL_API | Reading came from an external provider API. |
| MANUAL_TEST | Reading was created for prototype or testing purposes. |
| UNKNOWN | Source is unknown or not classified. |

---

# Pairing And Ownership

Every device must belong to exactly one authenticated user unless it is a system-level gateway device.

Users may only view and manage devices linked to their own account.

## Pairing Options

RepoCare may support two pairing styles:

### Gateway-Based Pairing

The Raspberry Pi or gateway is connected to the backend and associated with a user account.

The gateway sends readings for devices linked to that user.

This is the primary prototype direction.

### Flutter BLE Pairing

Flutter scans for compatible BLE devices and requests device registration through backend APIs.

This is secondary and may be used for compatible devices.

## Ownership Rules

- Device ownership is enforced by backend services.
- Reading ownership is enforced by backend services.
- Flutter must not be the source of truth for ownership.
- Hardware payloads must include enough identifiers for backend mapping.
- Backend must reject readings from unknown or unauthorized devices.

---

# Hardware Ingestion

Hardware ingestion is the process where the gateway sends readings to the backend.

The Hardware Team should use a documented backend ingestion contract.

The ingestion API is intended for Raspberry Pi, gateway, or trusted device bridge communication.

Expected future contract:

```text
shared/api-contracts/hardware-ingestion.md
```

Example future endpoint:

```text
POST /api/v1/hardware/readings
```

The exact endpoint is defined in the API contract, not this domain document.

---

# Hardware Payload Requirements

A hardware ingestion payload should provide enough information for backend validation.

Expected payload concepts:

```text
gatewayId
deviceId
uid or userLinkToken
readingType
value
unit
recordedAt
source
syncBatchId
metadata
```

Rules:

- Hardware payloads must not contain user passwords.
- Hardware payloads must not contain Firebase service account credentials.
- Gateway authentication must use a backend-controlled token or registration mechanism.
- Backend maps gateway/device data to the correct user.
- Backend validates every reading before storage.
- Backend normalizes units where needed.
- Backend rejects invalid or unauthorized readings.

---

# Backend Responsibilities

Backend services own:

- Device registration validation
- Device ownership enforcement
- Hardware ingestion validation
- Gateway authentication
- Reading normalization
- Unit validation
- Reading quality evaluation
- Firestore persistence
- Health Summary updates
- Health Alert generation
- AI context preparation

Backend services must not expose raw hardware packets directly to Flutter.

---

# Flutter Responsibilities

Flutter owns:

- Connected devices screen
- Pair device screen
- Device sync status display
- Latest readings display
- Simple reading history display
- Calling backend APIs
- Firebase Authentication token retrieval

Flutter must not:

- Access Firestore directly.
- Access Firebase Storage directly.
- Generate health alerts.
- Calculate health scores.
- Normalize raw sensor data as the source of truth.
- Perform clinical interpretation.
- Call external glucose provider APIs directly unless a future contract explicitly allows it.

---

# Hardware Team Responsibilities

The Hardware Team owns:

- Sensor setup
- Raspberry Pi or gateway setup
- BLE communication notes
- Device data collection
- Gateway-to-backend payload formatting
- Sync batch metadata
- Hardware connection status
- Hardware test data generation

The Hardware Team must follow shared ingestion contracts.

The Hardware Team must not bypass backend APIs to write directly to Firestore.

---

# AI Team Responsibilities

The AI Team may use processed sensor summaries as RAG context.

AI modules may use:

- Latest reading summaries
- Recent abnormal trends
- Device sync status
- Health Summary sensor context
- Backend-approved normalized reading data

AI modules must not use:

- Raw hardware packets
- Raw Firestore documents
- Firebase credentials
- Unvalidated readings
- Device secrets
- Gateway authentication tokens

AI responses must remain non-diagnostic.

---

# Health Summary Integration

Sensor readings may update Health Summary.

Examples:

- Update latest heart rate.
- Update latest oxygen saturation.
- Update last sensor sync.
- Update connected device summary.
- Update dashboard status if sensor data is missing or stale.

Health Summary should store lightweight dashboard-ready sensor information.

It should not store every raw reading.

---

# Health Alerts Integration

Backend may generate health alerts from sensor-related events.

Examples:

- Sensor has not synced recently.
- Device disconnected.
- Low battery detected.
- Reading failed validation.
- Reading value may need attention.
- Glucose API source stopped syncing.

Alerts must remain informational and non-diagnostic.

Alert severity is application-level priority, not clinical emergency severity.

---

# Firestore Relationship

Sensor-related data may use the existing `sensorReadings` collection.

The current Firebase structure stores readings in:

```text
sensorReadings
```

Expected reading fields:

```text
uid
deviceId
readingType
value
unit
recordedAt
receivedAt
source
syncBatchId
```

Future device metadata may require a separate collection such as:

```text
devices
```

or:

```text
connectedDevices
```

The final collection name should be decided before implementing device APIs.

---

# Near-Real-Time Sync

RepoCare supports near-real-time synced readings.

This means:

- Readings may appear shortly after the device or gateway sends them.
- Readings may arrive in batches.
- Readings may be delayed by network or device availability.
- The system does not guarantee continuous live monitoring.
- The system does not detect emergencies in real time.

Do not describe this feature as clinical live monitoring.

Use terms such as:

```text
synced readings
near-real-time updates
latest readings
recent readings
```

Avoid terms such as:

```text
life monitoring
emergency monitoring
clinical monitoring
continuous medical supervision
```

---

# Business Rules

## Ownership Rules

- Every reading must be linked to exactly one user.
- Every user may access only their own readings.
- Backend enforces ownership.
- Flutter and hardware payloads are not trusted as the final ownership authority.

---

## Validation Rules

Backend validates:

- Device identity
- User ownership
- Reading type
- Value format
- Unit
- Recorded timestamp
- Source
- Duplicate sync batch entries
- Gateway authorization

---

## Normalization Rules

Backend normalizes readings where needed.

Examples:

- Convert units when supported.
- Normalize GSR raw values into a stress-related value.
- Mark suspicious readings as `SUSPECT`.
- Reject impossible values as `INVALID`.

Flutter displays normalized backend DTOs.

---

## Storage Rules

- Valid readings may be stored in Firestore.
- Invalid readings may be rejected or stored only for debugging depending on backend policy.
- Raw hardware packets should not be exposed through public APIs.
- Reading history should be limited in Flutter APIs to avoid heavy responses.

---

## Safety Rules

- Sensor readings are informational only.
- Sensor readings are not clinical-grade measurements.
- Sensor readings must not be used for emergency detection.
- Sensor readings must not replace medical devices or healthcare professionals.
- Glucose readings must not be used for insulin decisions inside RepoCare.
- Alerts generated from readings must remain non-diagnostic.

---

# Feature Boundaries

## This Feature Owns

- Connected device concepts
- Sensor reading concepts
- Hardware ingestion boundaries
- Gateway integration rules
- Reading normalization boundaries
- Device sync status
- Reading history support
- Health Summary sensor input
- Health Alerts sensor input
- AI sensor context boundaries

---

## This Feature Does Not Own

- Medical report OCR
- Biomarker extraction from reports
- Meal image analysis
- AI chat response generation
- Health score formula details
- Clinical diagnosis
- Emergency response
- Device firmware implementation details
- External provider-specific glucose API implementation details

---

# Future Extensions

Future improvements may include:

- Dedicated `devices` Firestore collection.
- Device enrollment tokens.
- More BLE device support.
- More detailed sensor trends.
- Reading aggregation by day or week.
- Device battery history.
- Gateway dashboard.
- More advanced glucose API integration.
- Hardware simulator for testing.
- OpenAPI-generated device and reading contracts.