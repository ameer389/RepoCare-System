# RepoCare Architecture

RepoCare uses layered architecture to keep the system scalable and maintainable.

## Layers

- Presentation Layer: Android Activities, Fragments, adapters, layouts, UI state, and ViewModels.
- Application Layer: backend services for workflows such as OCR, AI orchestration, reminder generation, health scoring, and report analysis.
- Data Layer: backend repositories, Firebase Admin services, Firestore, Storage, and external API clients.
- Hardware Layer: BLE communication, sensor normalization, wearable integration, and device ingestion.

## Data Flow

1. Android collects user input or displays existing state.
2. ViewModels call repositories.
3. Android repositories call remote datasources and REST APIs.
4. Backend controllers validate HTTP boundaries and delegate to services.
5. Backend services coordinate OCR, AI, Firebase, repositories, and hardware processing.
6. Backend returns DTOs to Android for display.

## Communication Rules

- Activities and Fragments may communicate with ViewModels only.
- ViewModels may communicate with repositories.
- Android repositories may communicate with datasources and API clients.
- Controllers may communicate with services.
- Services may communicate with repositories, Firebase, AI, OCR, and hardware adapters.
- Repositories handle persistence boundaries only.

## Forbidden Patterns

- No business logic inside Activities or Fragments.
- No direct UI-to-Firebase or UI-to-database communication.
- No AI, OCR, biomarker, reminder, or health score logic inside Android UI.
- No God classes or feature managers that own unrelated workflows.
- No circular dependencies between features.

