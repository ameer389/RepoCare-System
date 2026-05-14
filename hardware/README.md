# RepoCare Hardware Layer

The hardware layer contains protocol notes and starter structure for BLE, wearable, Arduino, and Raspberry Pi integration.

Hardware responsibilities:

- Collect sensor readings.
- Normalize readings into documented payloads.
- Send readings to Android or backend ingestion APIs.
- Publish hardware events for asynchronous sensor communication.
- Avoid medical conclusions on-device unless explicitly approved by backend rules.

The publisher-subscriber pattern is limited to sensor and gateway communication. RepoCare reports, OCR, AI insights, and profile workflows remain API and service oriented.
