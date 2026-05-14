# RepoCare Team Ownership

This document defines lightweight ownership boundaries so the capstone team can work in parallel without mixing responsibilities.

## Frontend Team

Owns:

- `mobile-app/`
- Android `ui/`, `adapter/`, and `navigation/`
- Android ViewModels and UI state
- API consumption and screen-level validation

Does not own:

- Backend business rules
- Firebase Admin access
- AI prompt orchestration
- OCR or biomarker extraction logic

## Backend Team

Owns:

- `backend/`
- REST controllers, services, repositories, DTOs, and security
- Firebase Admin integration
- API contracts and backend validation
- Persistence and storage boundaries

Does not own:

- Android screen rendering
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
- Android UI flow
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
- Android feature business logic
