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

## Firebase Credentials

Authorized Backend and AI developers may receive a Firebase Dev service-account credential through a private team-approved channel.

The credential file must:

- Never be committed to Git.
- Never be stored inside the repository.
- Never be shared publicly.
- Never be given to Flutter, Hardware, or QA developers.

The backend uses Google Application Default Credentials. For local development, set `GOOGLE_APPLICATION_CREDENTIALS` to a secure path outside the repository.

This credential exists only so an authorized developer's local Spring Boot process can access Firebase Dev through normal backend infrastructure.

AI modules, AI provider adapters, RAG/retrieval code, and prompt code must never receive Firebase Admin credentials, use Firebase Admin SDK directly, or bypass backend repositories/services.

Windows PowerShell example:

```powershell
$env:GOOGLE_APPLICATION_CREDENTIALS="C:\secure-path\repocare-dev-service-account.json"
```

Do not put real credential paths or secret values in documentation, commits, chats, issue trackers, or screenshots.

## AI Provider And Embedding Secrets

AI provider secrets are backend-only environment values.

Current generation provider configuration uses:

```text
ANTHROPIC_API_KEY
```

Future Mayo RAG embedding support will require this variable when the RAG embedding implementation is enabled:

```text
GEMINI_API_KEY
```

Rules:

- These values are secrets.
- Never commit the values.
- Never log the values.
- Never put them in screenshots, chats, issue trackers, or documentation examples.
- Local developers provide them through their shell, IDE, or other private environment configuration.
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

Run these commands from `backend/`.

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

`GOOGLE_APPLICATION_CREDENTIALS` missing:

Set the environment variable in your shell before starting the backend. The value must point to an authorized Firebase Dev service-account JSON file outside the repository.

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
