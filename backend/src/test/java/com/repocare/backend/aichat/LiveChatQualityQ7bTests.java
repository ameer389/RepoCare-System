package com.repocare.backend.aichat;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.ai.chat.AiChatPromptBuilder;
import com.repocare.backend.ai.chat.AiChatSafetyPolicy;
import com.repocare.backend.ai.chat.ChatTermQuestions;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.context.MedicalReportBiomarkerContext;
import com.repocare.backend.ai.context.MedicalReportContext;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.history.ConversationHistoryService;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.ai.retrieval.HybridRetrievalManager;
import com.repocare.backend.ai.retrieval.ResponseContextPreparationService;
import com.repocare.backend.aichat.dto.SendChatMessageRequest;
import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.ChatMessageDocument;
import com.repocare.backend.firebase.document.ChatSessionDocument;
import com.repocare.backend.firebase.document.ChatTurnScopeDocument;
import com.repocare.backend.firebase.repository.ChatSessionRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

/**
 * Q7b: the four live failures from a phone test on an Arabic CBC report, exactly as typed, plus their EN variants and
 * edge cases. Chains run through the real message service, follow-up resolver, retrieval routing (optional intent
 * understanding disabled, the production default) and preparation; only persistence, personal-data reads and the model
 * are mocked. Each turn is summarized as "PURPOSE[codes] reportIds" from the persisted scope and context references.
 */
class LiveChatQualityQ7bTests {
    private static final String CBC = "cbc-report";
    private static final String OLDER_CBC = "older-cbc-report";
    private static final String LIPID = "lipid-report";
    private static final String FOREIGN = "foreign-report";
    private static final String CLARIFICATION_AR = "أي نتيجة أو موضوع صحي تقصد؟";
    private static final String EXPLANATION_EN = "Hemoglobin is a protein in red blood cells that carries oxygen.";
    private static final String EXPLANATION_AR = "الهيموغلوبين بروتين في كريات الدم الحمراء ينقل الأكسجين.";

    private final ObjectMapper mapper = new ObjectMapper();
    private final AuthenticatedFirebasePrincipal owner =
            new AuthenticatedFirebasePrincipal("owner-private-uid", "owner@example.com", null, true);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embedding = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository mayo = mock(MayoVectorKnowledgeRepository.class);
    private final AiProvider generation = mock(AiProvider.class);
    private final ChatSessionRepository sessions = mock(ChatSessionRepository.class);
    private final List<ChatMessageDocument> stored = new ArrayList<>();
    private final List<String[]> prompts = new ArrayList<>();
    private final AiChatMessageService chat = new AiChatMessageService(sessions, new ChatSessionCapacityPolicy(),
            new ConversationHistoryService(sessions), new ConversationQuestionResolver(),
            new HybridRetrievalManager(personal, embedding, mayo), new AiChatPromptBuilder(mapper),
            new AiChatSafetyPolicy(), generation, new ResponseContextPreparationService(personal, mapper));
    private final Logger logger = (Logger) LoggerFactory.getLogger(AiChatMessageService.class);
    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    /** What the model writes in the explanation; null for the default explanation. */
    private String modelExplanation;
    /** Report names of this user: name → (report, matches). */
    private final java.util.Map<String, PersonalContextRetrievalService.NamedMedicalReport> names = new java.util.HashMap<>();

    @BeforeEach
    void setup() {
        when(personal.retrieveMedicalReport(owner, CBC)).thenAnswer(c -> cbc(CBC, LocalDate.of(2026, 11, 1)));
        when(personal.retrieveMedicalReport(owner, OLDER_CBC)).thenAnswer(c -> cbc(OLDER_CBC, LocalDate.of(2026, 6, 1)));
        when(personal.retrieveMedicalReport(owner, LIPID)).thenAnswer(c -> lipid());
        when(personal.retrieveMedicalReport(owner, FOREIGN)).thenThrow(new ResourceNotFoundException("Medical report not found."));
        // The latest report is a lipid panel; the CBC is older, so a panel reply looks for the newest CBC.
        when(personal.retrieveLatestMedicalReport(owner)).thenAnswer(c -> lipid());
        when(personal.retrieveNewestMedicalReportWith(eq(owner), anyString())).thenAnswer(c ->
                List.of("HGB", "MCV", "MCH").contains(c.<String>getArgument(1)) ? Optional.of(cbc(CBC, LocalDate.of(2026, 11, 1)))
                        : Optional.empty());
        when(personal.retrieveNewestMedicalReportWithPanel(owner, "CBC")).thenAnswer(c -> Optional.of(cbc(CBC, LocalDate.of(2026, 11, 1))));
        when(personal.retrieveNewestMedicalReportNamed(eq(owner), anyString())).thenAnswer(c -> Optional.ofNullable(
                names.get(PersonalContextRetrievalService.reportNameKey(c.getArgument(1)))));
        when(personal.hasPersonalData(owner)).thenReturn(true);
        when(embedding.embed(anyString())).thenReturn(new EmbeddingResult("offline", 1536, new double[1536]));
        when(mayo.findNearest(any(), anyInt())).thenReturn(List.of());
        when(sessions.findByUidAndSessionId(owner.uid(), "session")).thenAnswer(c -> Optional.of(session()));
        when(sessions.appendExchange(anyString(), any(), any(), any())).thenAnswer(c -> {
            stored.add(c.getArgument(2));
            stored.add(c.getArgument(3));
            return session();
        });
        when(generation.generateText(anyString(), anyString())).thenAnswer(c -> {
            prompts.add(new String[] {c.getArgument(0), c.getArgument(1)});
            return reply(c.getArgument(1));
        });
        logs.start();
        logger.addAppender(logs);
    }

    @AfterEach
    void detachLogs() { logger.detachAppender(logs); }

    // ---- 2) A report referenced by its name ---------------------------------------------------------------------

    @Test
    void liveCbc4AfterAClarificationSummarizesTheReportWithThatName() {
        names.put("cbc4", new PersonalContextRetrievalService.NamedMedicalReport(cbc(CBC, LocalDate.of(2026, 11, 1)),
                LocalDate.of(2026, 11, 1), 1));
        seed("اشرح التقرير", null, CLARIFICATION_AR);
        var turn = send("cbc4");
        assertThat(route(turn)).isEqualTo("FULL_REPORT_SUMMARY[] cbc-report");
        assertThat(turn.answer()).contains("12.1", "g/dL").doesNotContain("CBC4", "cbc4", CLARIFICATION_AR);
        assertThat(turn.scope().contextType()).isEqualTo("MEDICAL_REPORT");
        assertThat(turn.scope().contextId()).isEqualTo(CBC);
        // The typed name never reaches the model or the logs.
        assertThat(turn.prompt().path("question").path("minimizedCurrentQuestion").asText()).isEqualTo("اشرح هذا التقرير");
        assertThat(turn.prompt().toString()).doesNotContainIgnoringCase("cbc4");
        assertThat(messages()).anyMatch(m -> m.startsWith("AI chat report name match: matches=1"))
                .allSatisfy(m -> assertThat(m).doesNotContainIgnoringCase("cbc4"));
        // A follow-up keeps that report.
        assertThat(route(send("Is my hemoglobin low?"))).isEqualTo("PERSONAL_INTERPRETATION[HGB] cbc-report");
    }

    @Test
    void englishReportNameWithAPendingBiomarkerQuestionAnswersItFromThatReport() {
        names.put("march labs", new PersonalContextRetrievalService.NamedMedicalReport(cbc(OLDER_CBC, LocalDate.of(2026, 6, 1)),
                LocalDate.of(2026, 6, 1), 1));
        seed("What is my hemoglobin?", null, AiChatSafetyPolicy.CLARIFICATION);
        var turn = send("March Labs");
        assertThat(route(turn)).isEqualTo("STORED_FACT[HGB] older-cbc-report");
        assertThat(turn.answer()).contains("12.1 g/dL");
        verify(personal, never()).retrieveLatestMedicalReport(owner);
    }

    @Test
    void duplicateReportNamesUseTheNewestAndSayItsDate() {
        names.put("cbc4", new PersonalContextRetrievalService.NamedMedicalReport(cbc(CBC, LocalDate.of(2026, 11, 1)),
                LocalDate.of(2026, 11, 1), 2));
        var arabic = send("cbc4", "تحليل");
        assertThat(arabic.answer()).startsWith("لديك أكثر من تقرير بهذا الاسم؛ هذا أحدثها بتاريخ ⁦2026-11-01⁩.");
        assertThat(route(arabic)).isEqualTo("FULL_REPORT_SUMMARY[] cbc-report");

        stored.clear();
        seed("Explain my report", null, AiChatSafetyPolicy.CLARIFICATION);
        var english = send("CBC4");
        assertThat(english.answer()).startsWith("You have more than one report with this name; this is the newest one, dated 2026-11-01.");
        assertThat(english.prompt().path("question").path("minimizedCurrentQuestion").asText()).isEqualTo("Explain this report");
    }

    @Test
    void aLatinReportNameInANewSessionIsAnsweredInEnglish() {
        // Same script rule as the term answers: a Latin-only message with no conversation is answered in English.
        names.put("cbc4", new PersonalContextRetrievalService.NamedMedicalReport(cbc(CBC, LocalDate.of(2026, 11, 1)),
                LocalDate.of(2026, 11, 1), 2));
        var turn = send("cbc4");
        assertThat(turn.answer()).startsWith("You have more than one report with this name; this is the newest one, dated 2026-11-01.");
        assertThat(turn.prompt().path("question").path("minimizedCurrentQuestion").asText()).isEqualTo("Explain this report");
    }

    // ---- 2a) A typed report name never reaches the model in a later turn --------------------------------------------

    @Test
    void aReportNameTurnIsMarkedAndAGeneralQuestionAfterItNeverSendsTheName() {
        names.put("cbc4", new PersonalContextRetrievalService.NamedMedicalReport(cbc(CBC, LocalDate.of(2026, 11, 1)),
                LocalDate.of(2026, 11, 1), 1));
        var name = send("cbc4");
        assertThat(name.scope().nameLookup()).isTrue();
        var general = send("What is diabetes?");
        assertThat(general.prompt().toString()).doesNotContainIgnoringCase("cbc4");
        assertThat(texts(general, "USER")).containsExactly("[report selected by name]");
        // The assistant reply of that turn is still continuity context.
        assertThat(texts(general, "ASSISTANT")).hasSize(1);
        assertThat(general.scope().nameLookup()).isFalse();
    }

    @Test
    void aSameReportFollowUpAfterAReportNameNeverSendsTheName() {
        names.put("cbc4", new PersonalContextRetrievalService.NamedMedicalReport(cbc(CBC, LocalDate.of(2026, 11, 1)),
                LocalDate.of(2026, 11, 1), 1));
        send("cbc4", "تحليل");
        var followUp = send("Is my hemoglobin low?");
        assertThat(route(followUp)).isEqualTo("PERSONAL_INTERPRETATION[HGB] cbc-report");
        assertThat(followUp.prompt().toString()).doesNotContainIgnoringCase("cbc4");
        assertThat(texts(followUp, "USER")).contains("[report selected by name]");
        // An Arabic answer uses the Arabic placeholder.
        var arabic = send("وش يعني هذا؟");
        assertThat(arabic.prompt().toString()).doesNotContainIgnoringCase("cbc4");
        assertThat(texts(arabic, "USER")).contains("[تم اختيار تقرير بالاسم]");
    }

    @Test
    void anOlderUnmarkedReportNameIsWithheldButOtherMessagesAreUnchanged() {
        // Stored before the marker existed: no nameLookup field, its scope records the CBC report.
        seed("cbc4", new ChatTurnScopeDocument("MEDICAL_REPORT", CBC, List.of(), "MEDICAL_REPORT", "FULL_REPORT_SUMMARY"),
                "**Summary:** 1 of your 3 results is outside the reference range.");
        seed("What is my hemoglobin?", new ChatTurnScopeDocument("MEDICAL_REPORT", CBC, List.of("HGB"), "MEDICAL_REPORT",
                "STORED_FACT", false), "Your hemoglobin: 12.1 g/dL — Low ↓.");
        when(personal.isNameOfOwnedReport(owner, CBC, "cbc4")).thenReturn(true);
        var turn = send("What is diabetes?");
        assertThat(turn.prompt().toString()).doesNotContainIgnoringCase("cbc4");
        assertThat(texts(turn, "USER")).containsExactly("[report selected by name]", "What is my hemoglobin?");
        // A message with an explicit false marker is never read again; a question is never looked up as a name.
        verify(personal, times(1)).isNameOfOwnedReport(eq(owner), anyString(), anyString());
    }

    @Test
    void anUnmarkedMessageThatIsNotTheReportNameKeepsItsText() {
        seed("cbc", new ChatTurnScopeDocument("MEDICAL_REPORT", CBC, List.of(), "MEDICAL_REPORT", "FULL_REPORT_SUMMARY"),
                "**Summary:** 1 of your 3 results is outside the reference range.");
        var turn = send("What is diabetes?");
        // "cbc" is a panel word, so it is never treated as a typed report name and needs no read.
        assertThat(texts(turn, "USER")).containsExactly("cbc");
        verify(personal, never()).isNameOfOwnedReport(any(), anyString(), anyString());
    }

    @Test
    void aReportNamedLikeAPanelKeepsThePanelRouting() {
        names.put("cbc", new PersonalContextRetrievalService.NamedMedicalReport(cbc(OLDER_CBC, LocalDate.of(2026, 6, 1)),
                LocalDate.of(2026, 6, 1), 1));
        seed("اشرح لي آخر تقرير", null, CLARIFICATION_AR);
        var turn = send("CBC");
        assertThat(route(turn)).isEqualTo("FULL_REPORT_SUMMARY[] cbc-report");
        verify(personal).retrieveNewestMedicalReportWithPanel(owner, "CBC");
        verify(personal, never()).retrieveNewestMedicalReportNamed(any(), anyString());
    }

    @Test
    void anUnknownNameIsNotAReportAndOrdinaryQuestionsAreNotLookedUp() {
        // No report of this user has the name (a foreign report's name is never returned by the owned lookup).
        var turn = send("cbc4");
        assertThat(turn.answer()).isEqualTo(ChatTermQuestions.UNRECOGNIZED_EN);
        assertThat(route(turn)).isEqualTo("UNKNOWN_TERM[] -");
        verify(personal, never()).retrieveMedicalReport(owner, FOREIGN);
        assertThat(prompts).isEmpty();
        clearInvocations(personal);
        send("What is diabetes?");
        send("Explain my latest report");
        verify(personal, never()).retrieveNewestMedicalReportNamed(any(), anyString());
    }

    // ---- 3) "What is X?" in a report-scoped turn -----------------------------------------------------------------

    @Test
    void liveWhatIsHgbOnTheAttachedReportExplainsItWithTheValueLine() {
        var turn = send("طيب وش هو HGB", "MEDICAL_REPORT", CBC);
        assertThat(route(turn)).isEqualTo("PERSONAL_INTERPRETATION[HGB] cbc-report");
        assertThat(turn.answer()).contains(EXPLANATION_AR, "نتيجة الهيموغلوبين", "12.1 g/dL", "منخفض ↓");
        assertThat(turn.system()).contains("TERM QUESTION");
        assertThat(turn.prompt().path("measurements").get(0).path("classificationLabel").asText()).isEqualTo("منخفض");

        var english = send("What is hemoglobin?", "MEDICAL_REPORT", CBC);
        assertThat(route(english)).isEqualTo("PERSONAL_INTERPRETATION[HGB] cbc-report");
        assertThat(english.answer()).contains(EXPLANATION_EN, "Your Hemoglobin:** 12.1 g/dL — Low ↓");
        assertThat(english.prompt().path("measurements").get(0).path("classificationLabel").asText()).isEqualTo("low");
    }

    @Test
    void whatIsXAfterAReportTurnUsesTheInheritedReport() {
        assertThat(route(send("اشرح التقرير", "MEDICAL_REPORT", CBC))).isEqualTo("FULL_REPORT_SUMMARY[] cbc-report");
        // The app sends follow-ups without a contextId.
        var turn = send("طيب وش هو HGB");
        assertThat(route(turn)).isEqualTo("PERSONAL_INTERPRETATION[HGB] cbc-report");
        assertThat(turn.answer()).contains(EXPLANATION_AR, "12.1");
        assertThat(turn.scope().contextId()).isEqualTo(CBC);
        verify(personal, never()).retrieveLatestMedicalReport(owner);
    }

    @Test
    void whatIsXNotInTheReportIsGeneralEducationOnly() {
        var attached = send("وش هو LDL", "MEDICAL_REPORT", CBC);
        assertThat(route(attached)).isEqualTo("GENERAL_EXPLANATION[LDL_C] -");
        assertThat(attached.prompt().path("measurements").size()).isZero();
        assertThat(attached.answer()).doesNotContain("12.1", "غير متوفرة", "unavailable");

        send("اشرح التقرير", "MEDICAL_REPORT", CBC);
        var inherited = send("What is LDL?");
        assertThat(route(inherited)).isEqualTo("GENERAL_EXPLANATION[LDL_C] -");
        assertThat(inherited.prompt().path("measurements").size()).isZero();
        assertThat(messages()).anyMatch(m -> m.contains("inherited report does not hold the requested result"));
    }

    @Test
    void whatIsXWithoutAReportScopeKeepsGeneralEducation() {
        var turn = send("وش هو HGB");
        assertThat(route(turn)).isEqualTo("GENERAL_EXPLANATION[HGB] -");
        assertThat(turn.prompt().path("measurements").size()).isZero();
        verify(personal, never()).retrieveLatestMedicalReport(owner);
        verify(personal, never()).retrieveMedicalReport(any(), anyString());
    }

    // ---- 4) Unknown and misspelled test names --------------------------------------------------------------------

    @Test
    void liveMvcOnTheAttachedReportSuggestsMcvAndYesAnswersTheOriginalQuestion() {
        var suggestion = send("ماذا عن ال MVC", "MEDICAL_REPORT", CBC);
        assertThat(suggestion.answer()).isEqualTo("هل تقصد MCV (متوسط حجم كريات الدم الحمراء)؟");
        assertThat(route(suggestion)).isEqualTo("DID_YOU_MEAN[MCV] -");
        assertThat(suggestion.scope().contextId()).isEqualTo(CBC);
        assertThat(prompts).isEmpty();

        // The app sends the reply without a contextId; the suggestion's verified report is reused.
        var yes = send("ايه");
        assertThat(route(yes)).isEqualTo("PERSONAL_INTERPRETATION[MCV] cbc-report");
        assertThat(yes.answer()).contains("متوسط حجم كريات الدم الحمراء (MCV)", "88 fL").doesNotContain("تقصد");
        assertThat(yes.prompt().path("question").path("minimizedCurrentQuestion").asText()).isEqualTo("ماذا عن ال MCV");
        assertThat(messages()).anyMatch(m -> m.equals("AI chat unknown term: outcome=SUGGESTION reportScoped=true terms=1"))
                .allSatisfy(m -> assertThat(m).doesNotContainIgnoringCase("mvc").doesNotContainIgnoringCase("mcv"));
    }

    @Test
    void englishMisspellingAfterAnInheritedReportAndOtherRepliesAreRoutedNormally() {
        send("Explain this report", "MEDICAL_REPORT", CBC);
        var suggestion = send("what about HGM?");
        assertThat(suggestion.answer()).isEqualTo("Did you mean HGB (hemoglobin)?");
        assertThat(suggestion.scope().contextId()).isEqualTo(CBC);
        var yes = send("yes");
        assertThat(route(yes)).isEqualTo("PERSONAL_INTERPRETATION[HGB] cbc-report");
        assertThat(yes.prompt().path("question").path("minimizedCurrentQuestion").asText()).isEqualTo("what about hemoglobin?");
        assertThat(yes.answer()).contains("12.1 g/dL");

        send("what about HGM?");
        // "no" is not an acceptance, and the unconfirmed code is never carried.
        var no = send("no");
        assertThat(no.scope().canonicalCodes()).isEmpty();
        assertThat(no.answer()).doesNotContain("12.1");
    }

    @Test
    void fuzzyMatchingWithZeroOrTwoCandidatesGivesTheBasicMessage() {
        var zero = send("ماذا عن ال XYZ", "MEDICAL_REPORT", CBC);
        assertThat(zero.answer()).isEqualTo(ChatTermQuestions.UNRECOGNIZED_AR);
        assertThat(route(zero)).isEqualTo("UNKNOWN_TERM[] -");
        // MCB is one edit from both MCH and MCV, which this report holds.
        var two = send("what about MCB?", "MEDICAL_REPORT", CBC);
        assertThat(two.answer()).isEqualTo(ChatTermQuestions.UNRECOGNIZED_EN);
        assertThat(prompts).isEmpty();
        assertThat(zero.answer() + two.answer()).doesNotContain("غير متاحة", "غير متوفرة", "unavailable", "source");
    }

    @Test
    void knownTermsAlwaysWinOverFuzzyMatching() {
        // The lipid report holds HDL only: LDL is a known term the report lacks, never "Did you mean HDL?".
        // Q11 (changed rows, were "The requested result is unavailable in this report." / "النتيجة المطلوبة غير متوفرة في
        // هذا التقرير."): no other report of this user holds LDL, so the Q3 not-found answer.
        var ldl = send("what about LDL?", "MEDICAL_REPORT", LIPID);
        assertThat(ldl.answer()).isEqualTo("I couldn't find LDL cholesterol in your reports.").doesNotContain("Did you mean");
        var arabic = send("ماذا عن LDL", "MEDICAL_REPORT", LIPID);
        assertThat(arabic.answer()).isEqualTo("لم أجد الكوليسترول LDL في تقاريرك.");
    }

    @Test
    void stoplistWordsAreNeverTreatedAsTestNames() {
        for (String ordinary : List.of("ok bro", "ههه", "and the?", "thanks")) {
            var turn = send(ordinary, "MEDICAL_REPORT", CBC);
            assertThat(turn.answer()).as(ordinary).isNotEqualTo(ChatTermQuestions.UNRECOGNIZED_EN)
                    .isNotEqualTo(ChatTermQuestions.UNRECOGNIZED_AR).doesNotContain("Did you mean", "هل تقصد");
        }
    }

    @Test
    void withoutAReportScopeThereIsNoSuggestion() {
        var mvc = send("MVC?");
        assertThat(mvc.answer()).isEqualTo(ChatTermQuestions.UNRECOGNIZED_EN);
        verify(personal, never()).retrieveMedicalReport(any(), anyString());
        // An education ask and a lower-case word keep the normal general answer.
        assertThat(send("what is TSH?").answer()).isNotEqualTo(ChatTermQuestions.UNRECOGNIZED_EN).doesNotContain("Did you mean");
        assertThat(send("what about water?").answer()).isNotEqualTo(ChatTermQuestions.UNRECOGNIZED_EN);
    }

    // ---- 1) English flag words inside Arabic answers --------------------------------------------------------------

    @Test
    void liveEnumTokensInAModelAnswerBecomeTheLocalizedLabel() {
        modelExplanation = "الهيموغلوبين (HGB) بروتين ينقل الأكسجين، وهذا مسجل كـ LOW في تقريرك. أما MCH وMCV فهي مؤشرات أخرى.";
        var arabic = send("اشرح الهيموغلوبين عندي", "MEDICAL_REPORT", CBC);
        assertThat(arabic.answer()).contains("وهذا مسجل على أنه منخفض في تقريرك", "(HGB)", "MCH", "MCV", "g/dL")
                .doesNotContain("LOW");
        assertThat(messages()).anyMatch(m -> m.equals("AI chat answer wording: internalTokensReplaced=1 answerLanguage=AR"));

        modelExplanation = "Your hemoglobin is recorded as LOW; HDL, LDL and MCH are not part of this STORED_FACT.";
        var english = send("Explain my hemoglobin", "MEDICAL_REPORT", CBC);
        assertThat(english.answer()).contains("recorded as low", "HDL, LDL and MCH", "the result in your report")
                .doesNotContain("LOW", "STORED_FACT");
    }

    // ---- helpers ----------------------------------------------------------------------------------------------

    private record Turn(String answer, List<String> referenceIds, ChatTurnScopeDocument scope, JsonNode prompt,
            String system) { }

    private Turn send(String question) { return send(question, null, null); }

    /** A first Arabic turn so a Latin-only message is answered in Arabic, as in the live session. */
    private Turn send(String question, String arabicHistory) {
        seed(arabicHistory, null, CLARIFICATION_AR);
        return send(question);
    }

    private Turn send(String question, String type, String id) {
        int before = prompts.size();
        var response = chat.sendMessage(owner, "session", new SendChatMessageRequest(question, type, id));
        var user = stored.get(stored.size() - 2);
        assertThat(user.content()).isEqualTo(question);
        JsonNode prompt = null;
        String system = null;
        if (prompts.size() > before) {
            try { prompt = mapper.readTree(prompts.get(prompts.size() - 1)[1]); }
            catch (Exception failure) { throw new AssertionError(failure); }
            system = prompts.get(prompts.size() - 1)[0];
        }
        return new Turn(response.assistantMessage().content(),
                response.assistantMessage().contextReferences().stream().map(r -> r.contextId()).toList(),
                user.scope(), prompt, system);
    }

    private static String route(Turn turn) {
        return turn.scope().purpose() + turn.scope().canonicalCodes().toString().replace(" ", "") + " "
                + (turn.referenceIds().isEmpty() ? "-" : String.join(",", turn.referenceIds()));
    }

    /** conversationContext texts of one role in the provider JSON of a turn. */
    private static List<String> texts(Turn turn, String role) {
        var texts = new ArrayList<String>();
        turn.prompt().path("conversationContext").forEach(t -> {
            if (role.equals(t.path("role").asText())) texts.add(t.path("text").asText());
        });
        return texts;
    }

    private List<String> messages() {
        return logs.list.stream().map(ILoggingEvent::getFormattedMessage).collect(Collectors.toList());
    }

    private void seed(String user, ChatTurnScopeDocument scope, String assistant) {
        stored.add(new ChatMessageDocument("seed-u-" + stored.size(), "USER", user, List.of(), Instant.EPOCH, scope));
        stored.add(new ChatMessageDocument("seed-a-" + stored.size(), "ASSISTANT", assistant, List.of(), Instant.EPOCH));
    }

    private ChatSessionDocument session() {
        return new ChatSessionDocument("doc-private", owner.uid(), "session", "Chat", Instant.EPOCH, Instant.EPOCH,
                List.copyOf(stored), List.of());
    }

    private String reply(String userPrompt) throws Exception {
        JsonNode json = mapper.readTree(userPrompt);
        boolean arabic = "AR".equals(json.path("language").path("answerLanguage").asText());
        String explanation = modelExplanation != null ? modelExplanation : arabic ? EXPLANATION_AR : EXPLANATION_EN;
        if (json.path("measurements").size() > 0)
            return mapper.writeValueAsString(java.util.Map.of("claims", List.of(), "explanation", explanation));
        return arabic ? "هذه معلومات صحية عامة مبسطة." : "This is short general health information.";
    }

    private static RetrievedPersonalContext cbc(String id, LocalDate date) {
        // The private report name "CBC4" is what the app shows in its source chip.
        return RetrievedPersonalContext.available("MEDICAL_REPORT", id, "CBC4", new MedicalReportContext(id, "CBC4", "CBC",
                "COMPLETED", date, List.of(row("HGB", "CBC", 12.1, "g/dL", 13.0, 17.0, "LOW"),
                        row("MCV", "CBC", 88.0, "fL", 80.0, 100.0, "NORMAL"),
                        row("MCH", "CBC", 29.0, "pg", 27.0, 33.0, "NORMAL"))));
    }

    private static RetrievedPersonalContext lipid() {
        return RetrievedPersonalContext.available("MEDICAL_REPORT", LIPID, "Lipids", new MedicalReportContext(LIPID, "Lipids",
                "LIPID_PROFILE", "COMPLETED", LocalDate.of(2026, 10, 1),
                List.of(row("HDL_C", "LIPID_PROFILE", 50.0, "mg/dL", 40.0, 60.0, "NORMAL"))));
    }

    private static MedicalReportBiomarkerContext row(String code, String panel, double value, String unit,
            double min, double max, String flag) {
        return new MedicalReportBiomarkerContext(code, code, panel, value, "EQ", unit, min, max, "RANGE", flag);
    }
}
