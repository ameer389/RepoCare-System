# RepoCare Code Conventions

## Java Naming

- Classes use `PascalCase`.
- Methods and fields use `camelCase`.
- Constants use `UPPER_SNAKE_CASE`.
- Packages use lowercase names under `com.repocare.app` or `com.repocare.backend`.

## Android Organization

Each feature package should use:

```text
ui/
viewmodel/
repository/
datasource/
model/
adapter/
utils/
```

Activities and Fragments must stay thin. They should render views, collect user actions, and observe ViewModel state.

Feature-specific ViewModels must live inside their feature package. `core/base` is reserved for reusable generic base classes only.

## Backend Organization

- Controllers expose REST endpoints and delegate immediately.
- Services own workflows and business rules.
- Repositories own persistence access.
- DTOs define request and response shapes.
- Firebase, AI, OCR, and hardware packages isolate external systems.

## File Rules

- Do not place Firebase calls in Android UI classes.
- Do not place medical logic in adapters, views, or controllers.
- Do not commit credentials, generated build outputs, or local IDE files.
- Do not let AI modules directly depend on Firebase, raw reports, or raw sensor sources.
- Do not build OCR as one giant parser. Prefer report-specific parser strategies and canonical biomarker normalization.
