# Hardware Protocols

Document transport payloads here before implementation. The shared Sensor Readings contract is authoritative; Flutter transports BLE data and the backend validates and normalizes it.

Example payload shape:

```json
{
  "deviceId": "device-demo",
  "readingType": "heartRate",
  "value": 72,
  "unit": "bpm",
  "recordedAt": "2026-01-01T12:00:00Z"
}
```

Current RepoCare Band reading names are `heartRate`, `spo2`, `bodyTemperature` (wrist skin temperature, unit `celsius`) and `stressLevel` (experimental estimate, unit `score`).

The RepoCare Band V1 BLE contract is [REPOCARE_BAND_BLE_PROTOCOL.md](REPOCARE_BAND_BLE_PROTOCOL.md). The firmware's own wire format is
[../repocare-band/PROTOCOL.md](../repocare-band/PROTOCOL.md).
