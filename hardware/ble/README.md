# BLE Integration

This is the primary RepoCare Band transport area. Readings must be sent to an authenticated backend API for validation, normalization, quality assignment, and persistence.

The RepoCare Band V1 service UUIDs, characteristic map, packet layouts, Sleep / Wake behaviour and the persistence
policy are defined in [../protocols/REPOCARE_BAND_BLE_PROTOCOL.md](../protocols/REPOCARE_BAND_BLE_PROTOCOL.md).
The firmware lives in [../repocare-band/](../repocare-band/README.md); its wire format is
[../repocare-band/PROTOCOL.md](../repocare-band/PROTOCOL.md).

The band connects directly over BLE (no pairing in system settings). The Flutter implementation is under
`mobile-app/lib/features/devices/data/repocare_band/`.
