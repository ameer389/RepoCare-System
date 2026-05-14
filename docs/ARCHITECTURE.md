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

## AI Module Boundaries

The AI layer is split into orchestration, retrieval, prompting, insights, recommendations, validation, and models.

- `RetrievalManager` is the abstraction between AI and system data.
- AI modules consume processed context, not raw reports, raw sensor data, or Firebase documents.
- AI orchestration coordinates specialized components instead of becoming one large engine.

## OCR And Biomarker Pipeline

The OCR pipeline is organized as modular stages: extraction, cleaning, report type detection, parsing, normalization, validation, aggregation, and storage handoff.

Report-specific parsers such as CBC, lipid profile, and glucose parsers should be added behind parser interfaces. Avoid one giant regex parser.

Canonical biomarkers should support aliases, unit mappings, reference ranges, categories, and confidence scores.

## Hardware Event Integration

RepoCare is not a fully event-driven distributed system. The core backend remains request/response based, service-oriented, and API-driven.

Publisher-subscriber concepts are limited to hardware and sensor communication because sensor data is asynchronous, periodic, and may arrive in batches.

Expected hardware flow:

```text
Sensor Device -> Gateway -> Publish Sensor Event -> Backend Consumer Services
```

Hardware events include `SensorReadingReceived`, `SensorDisconnected`, `LowBatteryDetected`, and `SyncCompleted`.

Report uploads, OCR completion, biomarker extraction, and AI insight generation should stay synchronous pipeline or service workflows unless a future requirement explicitly changes that boundary.

## Forbidden Patterns

- No business logic inside Activities or Fragments.
- No direct UI-to-Firebase or UI-to-database communication.
- No AI, OCR, biomarker, reminder, or health score logic inside Android UI.
- No God classes or feature managers that own unrelated workflows.
- No circular dependencies between features.
