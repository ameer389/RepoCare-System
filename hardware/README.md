# RepoCare Hardware Layer

The current prototype is the BLE-capable RepoCare Band:

- Seeed Studio XIAO nRF52840 Sense controller;
- ProtoCentral Pulse 3+ / MAX30102 for `heartRate` and `spo2`;
- ProtoCentral AS6221 for wrist `bodyTemperature`;
- DRV2605L and a 3V vibration motor for haptic capability.

## Layout

```text
hardware/
├── repocare-band/        RepoCare Band V1 firmware, Web Bluetooth dashboard and wire protocol
│   ├── PROTOCOL.md       BLE wire format (source of truth for UUIDs and packet layouts)
│   ├── firmware/         Arduino sketch (RepoCareBand/) and host unit tests (test/)
│   └── dashboard/        Web Bluetooth dashboard, reference decoder and stress estimator
├── protocols/            App/backend integration contracts (REPOCARE_BAND_BLE_PROTOCOL.md)
├── ble/                  BLE transport notes
├── arduino/              Arduino / XIAO notes
└── raspberry-pi/         Optional gateway notes
```

Build, flash and test instructions: [repocare-band/README.md](repocare-band/README.md).

Primary data flow:

```text
Health sensors -> XIAO nRF52840 Sense -> BLE -> RepoCare Flutter app
    -> authenticated backend API -> validation/normalization -> processed storage
```

Hardware and Flutter may collect/transport readings, but backend Sensor Readings owns validation, normalization, quality, and downstream processed data. Neither hardware nor Flutter writes application data directly to Firestore.

Raspberry Pi/gateway integration is retained as an optional/future alternative. Haptic output is a current hardware capability; backend haptic commands and alert-to-band vibration behavior are future implementation work.

Do not infer IMU, microphone/audio, PRV, or RMSSD reading types solely from controller capability. `stressLevel` needs separately approved hardware, and `glucose` is an optional external source rather than a RepoCare Band measurement.
