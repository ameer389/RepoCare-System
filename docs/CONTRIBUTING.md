# Contributing To RepoCare

## Branch Strategy

- `main`: integration branch and shared development deployment branch.
- No required `develop` branch is used for the current workflow.
- Use short-lived branches for focused changes.
- Examples: `feature/<name>`, `fix/<name>`, `docs/<name>`.
- Run relevant tests before merging to `main`.
- After Render Auto Deploy is enabled, changes merged or pushed to `main` may trigger Shared Dev Backend deployment.

## Commit Naming

Use short, meaningful commits:

- `feat: add report upload endpoint`
- `fix: handle expired Firebase token`
- `docs: update architecture boundaries`
- `refactor: move OCR logic into service`

## Pull Request Rules

Every pull request should explain:

- What changed.
- Which layer owns the change.
- How it was tested.
- Whether architecture boundaries were affected.

## Architecture Protection

Pull requests should be rejected if they add:

- Business logic inside Flutter screens or widgets.
- Direct Firestore calls from Flutter.
- Direct Firebase Storage calls from Flutter.
- AI logic inside Flutter.
- OCR or biomarker extraction logic inside Flutter.
- Backend business rules inside controllers.
- Circular dependencies between features.
- Direct Firebase access from AI modules.
