# Contributing To RepoCare

## Branch Strategy

- `main`: stable project foundation.
- `develop`: integration branch for active work.
- `feature/<name>`: feature branches.
- `fix/<name>`: bug fix branches.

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

Pull requests should be rejected if they add business logic to Activities, direct Firestore calls from UI, AI logic in Android, or circular dependencies.

