# AI Chat Quality Changes (November 2026)

Branch `fix/chat-quality`, items P1, P2, Q1–Q7b, Q9 and Q10; branch `fix/chat-q11`, item Q11. The rules live in
`shared/domain/ai-chat.md`. That file is the source of truth; this page only summarizes the work.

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
| Q7 | A personal-claim policy (EN/AR) is stated in the prompt and checked after generation (allowed example since 2026-11-26: "Your sodium is below its reference range." / "الصوديوم لديك أقل من المرجع.", the source-neutral wording of `KnowledgeBaseExplanations`). It blocks condition names, organ conclusions, work-ups and doses applied to the user. Symptom questions get their own rule and fallback. | Answers said "hyponatremia", "microcytic" or "your kidneys are healthy", or suggested scans and supplements. |
| Q7b | Localized classification labels instead of `HIGH`/`LOW` tokens; a report selected by its name ("cbc4"); "What is X?" in a report-scoped turn; did-you-mean for misspelled tests (MVC → MCV). | "مسجل كـ LOW" in answers, "cbc4" answered with a clarification, and "MVC" answered with "unavailable in this report". |
| Review | A typed report name is marked on its USER message (`nameLookup`) and replaced by "[report selected by name]" / "[تم اختيار تقرير بالاسم]" in every later `conversationContext`; older unmarked messages are checked against the report in their scope. Fixed Arabic answers moved to plain MSA, internal-sounding limit messages were rewritten, there is one CBC name ("تعداد الدم الكامل (CBC)") and one footer and clarification constant. | Found in the pre-merge review: the name could reach the model one turn later, and some fixed answers were dialect or internal-sounding. |
| Q9 | Tuned against the real model with an opt-in live tool. Fallback log lines name the matched rule (`rule=AR_ORGAN_FUNCTION_ADJ`). A rejected personal explanation becomes the Report Insights knowledge-base explanation (never a bare fact or "could not be verified"). Fewer false positives (mechanism and "used to assess" sentences, non-dose quantities, deferrals). A deterministic no-data check. Organ, anemia-type, band-reading, Heart Health Score and panel follow-up routing. Saudi spellings. Collapse, overdose and "can I take" answered deterministically with Saudi numbers. No general-information line on refusals; model footers and restated fact lines dropped. | Live probe on hs-a: bare fact lines after A1/A8/A11/C2/G3/H4/B4, old medical fallback for D6/P3, "could not be verified" for D3/A10, false "you have no data" (K1, R1, A3, H5, O3), R2 answered without the band data, US numbers for M2, symptom fallback for N2, the general-information line on refusals (E4/E10/E12), a duplicated fact line (C4) and K3 routed to the health summary. |
| Q10 | The no-data check runs only on answers with personal context (measurements, facts, a personal purpose or a first-person question), and conditional phrasing is never a claim. In general education, a third-person, non-numeric mention of unnamed medicines is not advice, and a rejected general-knowledge answer gets the Q5 fallback instead of the old medical fallback. Arabic tanween/accusative forms reach the organ-conclusion patterns, with "يعكس تحكماً جيداً" as its own rule. Arabic answers do not show English quote text; the quotes field is still validated. The live tool writes to `backend/local-eval/`. | Live probe after Q9: D1 "What is HbA1c?" got the no-data answer, P1 "Does hot weather affect blood pressure?" got the old medical fallback (`EN_MEDICINE_ADVICE` on "If you have high blood pressure or take blood pressure medications…"), A7 passed "يعكس تحكماً جيداً بمستويات الجلوكوز", and H5 showed an English Mayo quote inside an Arabic answer. |
| Q11 | Personal answers reject a body function inferred as adequate ("Your result suggests oxygen-carrying capacity is adequate", "تشير إلى استجابة مناعية منتظمة", "تعكس توازناً صحياً") and organ-cell stress tied to the user ("your liver cells may be experiencing … stress", "ارتفاعه قد يشير إلى إجهاد في خلايا الكبد"); mechanisms pass. A general answer for a user with data drops "share your results with me" sentences and adds "You can ask me about your result and I'll show it from your RepoCare reports." With `MEDICAL_REPORT` kept on every message, a result the attached report lacks comes from the newest report holding it, after "This report doesn't include hemoglobin. From your report dated <date>:"; general education in a report chat reads no report data. | Render probe render-final: the item-1 sentences passed every check, general answers asked a user with RepoCare data to share results, and the app's report chats (now `MEDICAL_REPORT` on every message) answered "What is my hemoglobin?" in a kidney-function chat, and "What is vitamin D?", with "The requested result is unavailable in this report." |

## Meals in chat (2026-11-26, branch `feat/meal-notes`)

Chat reads the user's meals. Rules: `shared/domain/ai-chat.md` (Source-specific answers, Meals) and the approved
meal-notes table `shared/domain/meal-notes.md` (v2, approved by Ameer on 2026-11-26; `LIMIT` and `POSITIVE` notes are
shown alike in chat).

| Change | Detail |
|--------|--------|
| Personal context | `PersonalContextRetrievalService.retrieveMealAnalysis` returns the user's COMPLETED meals from the last 7 days (at most 10, newest first) through `ai/context/RecentMealReader` (implemented by `meal/MealChatReader` on the existing meals list query; no new index), or one attached owned meal. Each meal: date (Asia/Riyadh), meal name, stored categories, stored note keys with their biomarker, flag, report date and range wording. Never images, food names, the nutrition summary or other AI text. |
| Answer | `ai/chat/MealChatAnswers` renders the stored keys with the approved table wording, in the answer language, with a fixed lead ("RepoCare doesn't judge whether a meal is right for you; …"), the table closing sentence once, and the standard footer. One biomarker group named in the question (sugar, cholesterol/fats, hemoglobin/iron) narrows the notes; since table v2 no row uses hemoglobin, so an iron question gets "no notes about hemoglobin". No provider call, so nothing about meals reaches a model. |
| Routing (`aichat/AiChatMessageService`, minimal) | A GENERAL health turn whose question names the user's own meal ("my lunch", "وجبتي", "غدائي", "meal notes", …) is answered by the meal answer after the safety answers and the report-name lookup; a retrieval that returns an available `MEAL_ANALYSIS` context (attached meal, follow-up) is answered the same way before any projection or prepared answer. When Meal Analysis is unavailable the old fixed message stays. |
| Safety | The table wording has no causation, diagnosis, treatment or "risk"/"خطر"; a test runs the personal-claim check, the final response check and those word limits on every possible note and on whole answers. Logs: `AI chat meal answer: meals=… notes=… topic=… answerLanguage=…` (counts and enum names only). |

Tests: `ai/chat/MealChatAnswersTests` (recognized and not-recognized questions in EN/AR, EN and AR answers, topic
filter, no meals, no notes, single meal, name cleaning, outdated keys, safety checks), `aichat/MealChatAnswerTests`
(end to end through `AiChatMessageService`: EN and AR sugar questions, attached meal, no meals, unavailable meals, urgent
wording first, a diet question that is not about the user's meals reads no meals, log content),
`ai/context/MealContextRetrievalTests`, `meal/MealChatReaderTests`. The existing chat tests that expect the fixed
unavailable message for an unsupported meal context still pass unchanged.

## Live evaluation tool (Q9)

`ChatLiveEvalTest` (test sources, disabled unless `-Dchat.live.eval=true`, like `MealAiLiveTest`) runs the live probe
questions for one test account through the real pipeline (real Firestore reads and Mayo retrieval, real model; chat
sessions in memory, so nothing is written to Firestore) and writes question, generated text, matched rule ids and final
answer to `backend/local-eval/chat-live-eval/<label>-<time>.md`. That local file is the only output; nothing is logged.
Since Q10 the folder is outside `target/`, so `./mvnw clean` keeps earlier runs, and `backend/.gitignore` ignores
`local-eval/` because the reports hold chat content.

```
cd backend
./mvnw test -Dtest=ChatLiveEvalTest -Dchat.live.eval=true -Dchat.live.eval.cbcReport=<rep_...> \
    -Dchat.live.eval.mixedReport=<rep_...> [-Dchat.live.eval.uid=<uid>] [-Dchat.live.eval.label=before] \
    [-Dchat.live.eval.cases=A1,A8] [-Dchat.live.eval.prompts=true]
```

Without `chat.live.eval.uid` the uid is the owner of the CBC report. `chat.live.eval.prompts=true` also writes the
request JSON (minimized results and Mayo evidence) to the local file. It needs `backend/.env` (Anthropic, Gemini and
Firebase credentials) and costs model calls.

## Main classes

- `aichat/AiChatMessageService`: the order of every turn. Safety answers first, then the topic gate, follow-ups, the report-name lookup, unknown terms, and finally retrieval or projection. Generation and all checks follow.
- `ai/chat`: `EmergencySignalDetector`, `MedicationDecisionDetector`, `ChatTopicClassifier`, `SymptomQuestionDetector`, `PersonalClaimSafetyPolicy`, `GeneralKnowledgePolicy`, `BoundedResultNarrativeCheck`, `ClassificationLabels`, `ChatTermQuestions`, `PreparedAnswerFormatter`, `PersonalSourceFormatter`, `AiChatPromptBuilder`.
- `ai/retrieval`: `FollowUpScopeResolver`, `MedicalQuestionProfile`, `HybridRetrievalManager`, `ResponseContextPreparationService`. `ai/context/PersonalContextRetrievalService` handles the newest-report-with-result, panel and name lookups.
- `firebase/document/ChatTurnScopeDocument`: the internal per-turn scope. It is never returned through the API.
- Q9: `ai/chat/KnowledgeBaseExplanations` (read-only use of `insight/knowledge/BiomarkerInsightKnowledgeBase`),
  `NoDataClaimCheck` (Q10: `applies`, `personalQuestion`), `OrganHealthQuestions`; `PersonalClaimSafetyPolicy.find`
  returns the category and rule id;
  `PreparedAnswerFormatter.knowledgeBaseAnswer`, `organAnswer`, `withoutDuplicatedLines`;
  `ResponseContextPreparationService.preparePanelReport` and `panelOnlyRequest`; `GeneralKnowledgePolicy.metaRefusal`.
- Q11: `PersonalClaimSafetyPolicy` rules `EN/AR_FUNCTION_INFERRED` and `EN/AR_ORGAN_CELL_STRESS`;
  `NoDataClaimCheck.withoutShareInvites` and `askAboutResult`; `ResponseContextPreparationService.generalEducationAsk`
  and `newestReportWith`; `AiChatMessageService.missingFromAttachedReport` and `notInAttachedReport`.

## Tests

After Q11 the full suite has 5,657 executed tests in 285 classes, with 0 failures and 2 skipped opt-in live tools (`MealAiLiveTest`, `ChatLiveEvalTest`); it passed on 2026-11-25 (`./mvnw clean test`). Q11 added 2 classes (`Q11PolicyTests`, `Q11ChatAnswerTests`, 95 tests), changed the expected output of 1 existing test (`LiveChatQualityQ7bTests.knownTermsAlwaysWinOverFuzzyMatching`: LDL missing from an attached lipid report with no other report holding it now gets "I couldn't find LDL cholesterol in your reports." / "لم أجد الكوليسترول LDL في تقاريرك." instead of "The requested result is unavailable in this report."), and added cases S1–S8, T1–T4, U1–U2, V1–V7 and W1–W6 to the live tool. Q11 live tool runs (hs-a, real model, 33 cases): before Q11 23 PASS / 6 FAIL (U1, U2, V4, W4: "unavailable in this report" for hemoglobin in a kidney-function chat; V5, W5: the same for "What is vitamin D?"), and S4 showed "هذا التوزيع يعكس توازناً طبيعياً في أنواع خلايا المناعة"; after Q11 29 PASS / 0 FAIL, with `EN_FUNCTION_INFERRED` rejecting A11, S3 and V4 ("suggesting adequate oxygen-carrying capacity", "indicating normal clotting support", "consistent with adequate oxygen-carrying capacity") and `EN_ORGAN_CELL_STRESS` rejecting A10 ("…clues about the nature of liver injury", after the user's high ALT). Before Q11 the suite had 5,562 executed tests in 283 classes and passed on 2026-11-25 after Q10. Q10 added 2 classes (`Q10PolicyTests`, `Q10ChatAnswerTests`, 88 tests) and updated the expected output in 3 existing classes. After Q9 it was 5,474 tests in 281 classes. Before Q9 it was 5,112 tests in 271 classes. The branch adds 40 test classes and removes the 2 legacy-path test classes; Q9 added 10 of them (362 executed tests) and updated the expected fallback text and log format in 7 existing classes.

Q9 live tool runs (hs-a, real model; the model varies between runs):

| Run | Probe checks | Fallbacks | "could not be verified" |
|-----|--------------|-----------|-------------------------|
| Before Q9 (logging only) | 8 PASS, 13 FAIL | 10 | 3 |
| After the first changes | 19 PASS, 2 FAIL | 12, all now with the knowledge-base answer | 0 |
| After tuning | 20 PASS, 1 FAIL | 6 | 0 |

Of the last 6: A10 (the model stitched two sentences into one "verbatim" quote) and E6 (a real "ليس لدي نتائج" claim) are correct rejections, E5 is a real third-person work-up, and B5, C3 and P3 were false positives fixed after that run (unit-tested with the exact sentences, not re-run live).

## Known limitations

- **Regex-based safety and routing.** Urgent, medication, topic, symptom, follow-up and claim checks use keyword and regex lists in EN, MSA and Saudi dialect. They are bounded safety nets, not clinical triage. Unlisted wording falls through to the normal guarded pipeline, and some educational questions ("what causes chest pain?") deliberately get the emergency answer.
- **Fuzzy matching is Latin-only.** Did-you-mean covers Latin words of 2–6 letters, at distance 1, compared only with tests in the scoped report. Misspelled Arabic test names are not suggested.
- **No conversation history for source answers.** Band, alert, summary, device and profile explanations do not get `conversationContext`; only prepared answers do.
- **Duplicated vocabulary.** Follow-up words, question starters and Arabic folding exist in several classes (see the review notes). A change in one place must be repeated in the others.
- **Q9 scope.** Organ questions cover the liver and kidneys only, and condition-type questions cover anemia only. The
  live tool's reports (`backend/local-eval/`, git-ignored) hold chat content and must stay local.
- **Q11 scope.** The attached-report lookup covers one known biomarker; two or more missing results keep the limitation
  text. In a report chat the new reroute covers education asks ("what is / tell me about X"); a general question that is
  not about the report ("Does hot weather affect blood pressure?") already reads no report data. A bare state
  without an inference verb ("توزيع أنواع الخلايا البيضاء متوازن", seen live in H1) is not a Q11 rule.
- **Not covered:** Mayo coverage beyond laboratory tests, and the semantic intent classifier (`REPOCARE_AI_INTENT_ENABLED`, still off by default). Meals are covered since 2026-11-26 (see "Meals in chat" below).
- **Meals in chat.** Meal questions are recognized by possessive or dated meal words only (EN, MSA, Saudi dialect); "what should I eat for my cholesterol?" stays a normal question. Meal history is read with the existing meals list query, which reads all of the user's meal documents before the 7-day / 10-meal filter in memory (no new index). Proper fix: composite index `mealAnalyses` (`uid` ASC, `createdAt` DESC), then `orderBy` + `limit` (see `docs/FEATURE_REVIEW_2026-11.md`, Meal Analysis).

## Follow-up work (separate branch)

Planned right after this merge, in its own branch, because it also affects Reports, Health Summary and Trends:

- **Bounded repository queries.** Today `FirestoreMedicalReportReadRepository.findByUidOrderByUploadedAtDesc` reads all of a user's reports, and `findByUidAndReportId` runs that same query and filters it. `FirestoreChatSessionRepository.findByUidAndSessionId` likewise reads all of a user's sessions, and chat reads the session twice per message. The follow-up adds ordered, limited queries (the 50 newest reports for the name lookup, 20 for the result and panel lookups, 1 for the latest report), a direct document read for a report or session by id, and a single session read per message. Ownership checks stay as they are.
