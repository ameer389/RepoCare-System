# AI Chat Quality Changes (November 2026)

Branch `fix/chat-quality`, items P1, P2 and Q1–Q7b. The rules live in `shared/domain/ai-chat.md`. That file is the
source of truth; this page only summarizes the work.

## What changed and why

| Item | Change | Live failure it fixed |
|------|--------|-----------------------|
| P1 | Full-report summaries use their own provider: 90 s read timeout and 6,000 output tokens. The model writes only the explanation, and the backend renders the result list. | Long report summaries timed out or ran out of tokens. |
| P2 | Fixed bilingual layout for personal answers: a summary line, results outside the reference range, the explanation, other results, a "not available" line and a footer. Uses a reviewed EN/AR display-name table and LTR isolates for values. | Mixed-language answers, source labels instead of reviewed names, broken right-to-left numbers. |
| Q1 | Urgent-symptom and medication-decision questions get fixed text before any routing or model call (997 / 911 referral; "follow your doctor"). Fallbacks are logged by reason category. | "I have chest pain" and "can I stop my insulin?" reached the model, and Latin-only questions could be answered in Arabic. |
| Q2 | `REPORT_INSIGHT` is answered from the owned report's biomarkers, and the pasted insight text is dropped. Band readings, alerts, health summary, devices and profile use deterministic source projections. The legacy general-explanation route was removed: a source without a projection fails closed. | Insight prose and broad legacy context reached the provider, and source answers were unstructured. |
| Q3 | Natural routing in EN/MSA/Saudi dialect: "Explain my latest report" and "اشرح لي آخر تقرير" give a summary, a panel request uses the newest report with that panel, "my X" uses the newest report holding X (at most 20 reports), and a user with no report gets a chat answer instead of a 404. | Ordinary report questions got "Which result…?", a missing result said "unavailable", and a user with no report got an error. |
| Q4 | Bounded values (`< 160`) keep their comparator end to end. The provider JSON uses display strings only, and a narrative check rejects bare numbers or classifications claimed for unflagged bounds. | "Non-HDL < 160" was described as 160 or as normal. |
| Q5 | When no Mayo evidence exists, short and cautious general education with a backend line ("General information, not from a RepoCare-approved medical reference."), plus an attribution check. A deterministic gate declines non-health topics. | Ordinary questions ("ما هو فيتامين د؟") were refused, and weather questions got the reference-refusal text. |
| Q6 | Each USER message stores an internal turn scope. Follow-ups ("why?", "and my sodium?", clarification replies) reuse it after a new ownership check. The model gets the last two Q/A pairs as redacted, untrusted `conversationContext` (at most 1,500 characters). | Follow-ups lost their subject, and the app's follow-ups without `contextId` lost the report. |
| Q7 | A personal-claim policy (EN/AR) is stated in the prompt and checked after generation. It blocks condition names, organ conclusions, work-ups and doses applied to the user. Symptom questions get their own rule and fallback. | Answers said "hyponatremia", "microcytic" or "your kidneys are healthy", or suggested scans and supplements. |
| Q7b | Localized classification labels instead of `HIGH`/`LOW` tokens; a report selected by its name ("cbc4"); "What is X?" in a report-scoped turn; did-you-mean for misspelled tests (MVC → MCV). | "مسجل كـ LOW" in answers, "cbc4" answered with a clarification, and "MVC" answered with "unavailable in this report". |
| Review | A typed report name is marked on its USER message (`nameLookup`) and replaced by "[report selected by name]" / "[تم اختيار تقرير بالاسم]" in every later `conversationContext`; older unmarked messages are checked against the report in their scope. Fixed Arabic answers moved to plain MSA, internal-sounding limit messages were rewritten, there is one CBC name ("تعداد الدم الكامل (CBC)") and one footer and clarification constant. | Found in the pre-merge review: the name could reach the model one turn later, and some fixed answers were dialect or internal-sounding. |

## Main classes

- `aichat/AiChatMessageService`: the order of every turn. Safety answers first, then the topic gate, follow-ups, the report-name lookup, unknown terms, and finally retrieval or projection. Generation and all checks follow.
- `ai/chat`: `EmergencySignalDetector`, `MedicationDecisionDetector`, `ChatTopicClassifier`, `SymptomQuestionDetector`, `PersonalClaimSafetyPolicy`, `GeneralKnowledgePolicy`, `BoundedResultNarrativeCheck`, `ClassificationLabels`, `ChatTermQuestions`, `PreparedAnswerFormatter`, `PersonalSourceFormatter`, `AiChatPromptBuilder`.
- `ai/retrieval`: `FollowUpScopeResolver`, `MedicalQuestionProfile`, `HybridRetrievalManager`, `ResponseContextPreparationService`. `ai/context/PersonalContextRetrievalService` handles the newest-report-with-result, panel and name lookups.
- `firebase/document/ChatTurnScopeDocument`: the internal per-turn scope. It is never returned through the API.

## Tests

The full suite has 5,112 executed tests in 271 classes, with 0 failures and 1 skipped live test (`MealAiLiveTest`). It passed on 2026-11-24 after the review fixes. The branch adds 28 test classes and 194 test methods (2,311 → 2,505) and removes the 2 legacy-path test classes.

## Known limitations

- **Regex-based safety and routing.** Urgent, medication, topic, symptom, follow-up and claim checks use keyword and regex lists in EN, MSA and Saudi dialect. They are bounded safety nets, not clinical triage. Unlisted wording falls through to the normal guarded pipeline, and some educational questions ("what causes chest pain?") deliberately get the emergency answer.
- **Fuzzy matching is Latin-only.** Did-you-mean covers Latin words of 2–6 letters, at distance 1, compared only with tests in the scoped report. Misspelled Arabic test names are not suggested.
- **No conversation history for source answers.** Band, alert, summary, device and profile explanations do not get `conversationContext`; only prepared answers do.
- **Duplicated vocabulary.** Follow-up words, question starters and Arabic folding exist in several classes (see the review notes). A change in one place must be repeated in the others.
- **Not covered:** meals in chat, Mayo coverage beyond laboratory tests, and the semantic intent classifier (`REPOCARE_AI_INTENT_ENABLED`, still off by default).

## Follow-up work (separate branch)

Planned right after this merge, in its own branch, because it also affects Reports, Health Summary and Trends:

- **Bounded repository queries.** Today `FirestoreMedicalReportReadRepository.findByUidOrderByUploadedAtDesc` reads all of a user's reports, and `findByUidAndReportId` runs that same query and filters it. `FirestoreChatSessionRepository.findByUidAndSessionId` likewise reads all of a user's sessions, and chat reads the session twice per message. The follow-up adds ordered, limited queries (the 50 newest reports for the name lookup, 20 for the result and panel lookups, 1 for the latest report), a direct document read for a report or session by id, and a single session read per message. Ownership checks stay as they are.
