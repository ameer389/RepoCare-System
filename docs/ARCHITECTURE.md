# RepoCare Architecture

RepoCare uses layered architecture to keep the system scalable and maintainable.

## Layers

- Presentation Layer: Flutter screens, widgets, state management, navigation, UI state, and visualization.
- Application Layer: backend services for workflows such as OCR, AI orchestration, health alert generation, health scoring, report analysis, and health summary generation.
- Data Layer: backend repositories, Firebase Admin services, Firestore, Firebase Storage, and external API clients.
- Hardware Layer: BLE communication, sensor normalization, wearable integration, and device ingestion.

## Data Flow

1. Flutter collects user input or displays existing state.
2. Flutter state/repository layer calls backend REST APIs.
3. Flutter sends the Firebase ID Token with every protected request.
4. Backend security verifies the Firebase ID Token using Firebase Admin SDK.
5. Backend controllers validate HTTP boundaries and delegate to services.
6. Backend services coordinate OCR, AI, Firebase, repositories, health summaries, and hardware processing.
7. Backend returns DTOs to Flutter for display.

## Communication Rules

- Flutter screens and widgets may communicate only with Flutter state/repository layers.
- Flutter repositories may communicate only with backend REST APIs and Firebase Authentication.
- Flutter must not communicate directly with Firestore or Firebase Storage.
- Controllers may communicate with services.
- Services may communicate with repositories, Firebase Admin, AI, OCR, and hardware adapters.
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

- No business logic inside Flutter screens or widgets.
- No direct Flutter-to-Firestore communication.
- No direct Flutter-to-Firebase Storage communication.
- No AI, OCR, biomarker extraction, health alert generation, or health score logic inside Flutter UI.
- No God classes or feature managers that own unrelated workflows.
- No circular dependencies between features.
