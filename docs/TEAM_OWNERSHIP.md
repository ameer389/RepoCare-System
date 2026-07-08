# RepoCare Team Ownership

This document defines lightweight ownership boundaries so the capstone team can work in parallel without mixing responsibilities.

## Frontend Team

Owns:

- `mobile-app/`
- Flutter screens, widgets, navigation, UI state, and presentation logic
- Flutter API consumption through repositories/datasources
- Firebase Authentication client flow
- Screen-level validation and user feedback

Does not own:

- Backend business rules
- Firebase Admin access
- Direct Firestore access
- Direct Firebase Storage access
- AI prompt orchestration
- OCR or biomarker extraction logic
- Health score calculation logic

## Backend Team

Owns:

- `backend/`
- REST controllers, services, repositories, DTOs, and security
- Firebase Admin integration
- API contracts and backend validation
- Persistence and storage boundaries

Does not own:

- Flutter screen rendering
- Device firmware
- Raw AI model behavior

## AI Team

Owns:

- `backend/src/main/java/com/repocare/backend/ai/`
- `backend/src/main/java/com/repocare/backend/ocr/`
- Retrieval, prompting, insights, recommendations, validation, and report extraction concepts
- Biomarker normalization and confidence scoring rules

Does not own:

- Direct Firebase access from AI modules
- Flutter UI flow
- Hardware transport protocols

## Hardware Team

Owns:

- `hardware/`
- BLE notes and gateway concepts
- Hardware-only publisher-subscriber event concepts
- Sensor payload structure and synchronization metadata
- Arduino and Raspberry Pi integration plans

Does not own:

- Medical interpretation
- Backend insight generation
- Flutter feature business logic
