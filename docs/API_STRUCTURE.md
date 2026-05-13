# RepoCare API Structure

All backend APIs use `/api` as the root path.

## Endpoint Groups

- `/api/auth`: authentication and session validation.
- `/api/reports`: upload, OCR, biomarkers, and report insight workflows.
- `/api/ai-chat`: health assistant conversations.
- `/api/trends`: historical health trend summaries.
- `/api/reminders`: reminders and follow-up suggestions.
- `/api/meals`: meal analysis workflows.
- `/api/profile`: health profile management.
- `/api/hardware`: sensor and wearable ingestion.

## Response Shape

```json
{
  "success": true,
  "data": {},
  "error": null
}
```

## Naming Rules

- Use nouns for resources.
- Use plural endpoint groups.
- Keep request and response DTOs explicit.
- Do not expose Firebase document structure directly as public API shape.

