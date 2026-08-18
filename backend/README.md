# RepoCare Backend

Spring Boot backend foundation for RepoCare, the AI-Powered Health Insight Platform.

This module owns the server-side boundary for authorization, business workflows, persistence, report processing, OCR, AI orchestration, health summaries, alerts, and sensor normalization. This foundation phase intentionally includes only the runnable Spring Boot skeleton.

## Stack

- Java 17
- Spring Boot 3.5.16
- Maven with Maven Wrapper
- Packaging: jar

## Commands

Run tests:

```powershell
.\mvnw.cmd test
```

Compile:

```powershell
.\mvnw.cmd compile
```

Run locally:

```powershell
.\mvnw.cmd spring-boot:run
```

Run with the development profile:

```powershell
.\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=dev
```

Health check:

```text
GET /actuator/health
```

## Current Scope

Firebase Admin SDK integration is intentionally deferred to the next phase. Flutter clients must use Firebase Authentication only for authentication, retrieve a Firebase ID token, and send that token to backend APIs once token verification is implemented.

Clients must not directly access Cloud Firestore or Firebase Storage. Those infrastructure boundaries belong to the Spring Boot backend.
