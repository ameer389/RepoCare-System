# RepoCare Local Development

## Purpose

Backend and AI developers run the Spring Boot backend locally before integrating changes into the shared development backend.

Local development uses the same backend boundaries defined in the RepoCare architecture: Flutter calls backend APIs, Spring Boot owns Firebase Admin access and business logic, and Firebase Dev is the shared development Firebase environment.

## Prerequisites

- Java 17
- Git
- A local checkout of the RepoCare repository
- Maven Wrapper from the `backend/` directory
- Authorized access to RepoCare Firebase Dev

Developers do not need to install Maven globally because the backend includes Maven Wrapper scripts.

Docker is not required for normal Backend or AI local development. Docker is used only for Render deployment packaging.

## Local Configuration File (`backend/.env`)

Instead of typing environment variables in every terminal, put them in a local file:

```powershell
Copy-Item backend\.env.example backend\.env
```

Then fill in the values you need. The template lists every variable the backend reads, with a one-line comment on whether it is required and what its default is.

Rules:

- `backend/.env` is git-ignored. Never commit it, screenshot it, or paste it into chats or issues. `backend/.env.example` is the only env file that is tracked.
- The file is resolved relative to the working directory, so start the backend from `backend/` (as with `.\mvnw.cmd spring-boot:run`). Starting from the repository root silently ignores it.
- It is not loaded under the `test` profile, so tests behave exactly as before.
- A missing file is not an error. The backend then uses only the shell environment.
- Format: `KEY=value`, one per line, no quotes. An empty value overrides the default, which is why defaulted variables stay commented out in the template.
- Only Spring-configured settings are read from `.env`. `GOOGLE_APPLICATION_CREDENTIALS` and the Mayo and test tools are read from the OS environment only (see the bottom of `.env.example`).
- Render does not use this file. Render keeps its environment variables and secret files in the dashboard.

## Firebase Credentials

Authorized Backend and AI developers may receive a Firebase Dev service-account credential through a private team-approved channel.

The credential file must:

- Never be committed to Git.
- Never be stored inside the repository.
- Never be shared publicly.
- Never be given to Flutter, Hardware, or QA developers.

The backend uses Google Application Default Credentials for Firebase Admin, unless a credentials file is set. Keep the file outside the repository and choose one of these two ways to point the backend at it:

- Recommended: set `REPOCARE_FIREBASE_CREDENTIALS_PATH` to the file's full path in `backend/.env`. The backend reads that file directly for Firebase Admin and Document AI.
- Alternative: set `GOOGLE_APPLICATION_CREDENTIALS` in your shell before starting the backend (example below). This is the Application Default Credentials path that Render uses too.

`GOOGLE_APPLICATION_CREDENTIALS` in `backend/.env` has no effect, because Google's libraries read it only from the OS environment.

This credential exists only so an authorized developer's local Spring Boot process can access Firebase Dev through normal backend infrastructure.

AI modules, AI provider adapters, RAG/retrieval code, and prompt code must never receive Firebase Admin credentials, use Firebase Admin SDK directly, or bypass backend repositories/services.

Windows PowerShell alternative (shell environment, for the current terminal only):

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS="C:\secure-path\repocare-dev-service-account.json"
```

Do not put real credential paths or secret values in documentation, commits, chats, issue trackers, or screenshots.

## AI Provider And Embedding Secrets

AI provider secrets are backend-only environment values.

Both keys are required: outside the `test` profile the backend does not start when either one is missing or blank.

```text
ANTHROPIC_API_KEY   # AI Chat and meal analysis
GEMINI_API_KEY      # Mayo RAG embeddings only (Gemini never writes chat answers)
```

Meal analysis uses one AI request by default. Set `MEAL_AI_REVIEW_ENABLED=true` in `backend/.env` to enable a second review request for completed analyses. Each user may start at most 20 analyses per rolling hour and 50 per rolling day (`REPOCARE_MEAL_ANALYSIS_LIMIT_PER_HOUR`, `REPOCARE_MEAL_ANALYSIS_LIMIT_PER_DAY`); the counts are kept in memory and reset when the backend restarts.

Rules:

- These values are secrets.
- Never commit the values.
- Never log the values.
- Never put them in screenshots, chats, issue trackers, or documentation examples.
- Local developers provide them in `backend/.env` (see Local Configuration File above), or through their shell or IDE environment configuration.
- Flutter must never receive them.
- Gemini is used only for embeddings and semantic retrieval, not AI Chat answer generation.

## Spring Profile

The backend has a `dev` Spring profile for local development logging.

Run with the development profile from `backend/`:

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

The backend port is configured as `PORT` when present, otherwise `8080`. Local development therefore defaults to:

```text
http://localhost:8080
```

## Commands

Run these commands from `backend/`. Starting from `backend/` is also what makes `backend/.env` load.

Compile:

```powershell
.\mvnw.cmd compile
```

Run tests:

```powershell
.\mvnw.cmd test
```

Run locally:

```powershell
.\mvnw.cmd spring-boot:run
```

Run locally with the development profile:

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

## Verification

Health check:

```text
GET /actuator/health
```

Authenticated APIs additionally require a Firebase ID Token:

```text
Authorization: Bearer <Firebase ID Token>
```

Flutter uses Firebase Authentication to obtain the ID token. The backend verifies it with Firebase Admin SDK.

## Team Access Model

Backend and AI developers:

- Run the backend locally.
- May receive authorized Firebase Dev Admin credentials through the approved private channel.
- Must keep Firebase Admin credentials outside Git and outside the repository.

Flutter, QA, and Hardware developers:

- Do not receive Firebase Admin credentials.
- Use documented backend API boundaries.
- Later use the Shared Dev Backend URL where appropriate.

RepoCare architecture rules still apply:

- Flutter must not access Firestore or Firebase Storage directly.
- Hardware must not write directly to Firestore.
- AI must not receive Firebase credentials or raw Firestore documents.
- Spring Boot owns Firebase Admin access, persistence, authorization, and backend business workflows.

## Troubleshooting

Credentials missing:

Set `REPOCARE_FIREBASE_CREDENTIALS_PATH` in `backend/.env`, or `GOOGLE_APPLICATION_CREDENTIALS` in your shell before starting the backend. Either must point to an authorized Firebase Dev service-account JSON file outside the repository. If you set the `.env` value but the backend still reports missing credentials, check that you started it from `backend/`.

Invalid credential path:

Check that the file exists at the configured path and that the current terminal session can read it. Do not move the file into the repository.

Firebase permission failure:

Confirm that you are using the approved Firebase Dev credential and that the service account has the required Firebase Auth and Firestore permissions.

Port already in use:

Stop the process using port `8080`, or temporarily set another port for the current shell:

```powershell
$env:PORT="8081"
```

Wrong Spring profile:

Use `-Dspring-boot.run.profiles=dev` for the local development profile. Tests use the `test` profile and mock Firebase/Firestore dependencies.
