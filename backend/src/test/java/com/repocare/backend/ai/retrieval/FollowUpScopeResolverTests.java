package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver.Kind;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver.PreviousTurn;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver.TurnScope;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** Q6: deterministic follow-up resolution (no data reads, no provider). */
class FollowUpScopeResolverTests {
    private final FollowUpScopeResolver resolver = new FollowUpScopeResolver();
    private final PreviousTurn creatinineFact = new PreviousTurn("What is my creatinine?",
            new TurnScope("GENERAL", null, List.of("CREATININE"), "MEDICAL_REPORT", "STORED_FACT"), "Your Creatinine: 1.4 mg/dL");

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            // Carry: short or reference-word messages with no subject of their own
            "Is that high?|CARRY|Explain whether my creatinine result is high.",
            "Why?|CARRY|Explain my creatinine result.",
            "is it normal?|CARRY|Explain whether my creatinine result is normal.",
            "Is that dangerous?|CARRY|Explain the health significance of my creatinine result.",
            "what does that mean?|CARRY|Explain my creatinine result.",
            "Is that high for someone like me?|CARRY|Explain whether my creatinine result is high.",
            "Is that high for a woman my age?|NONE|",
            "how much?|CARRY|What is my creatinine?",
            "طيب وش يعني هذا؟|CARRY|Explain my creatinine result.",
            "ليش؟|CARRY|Explain my creatinine result.",
            "يعني؟|CARRY|Explain my creatinine result.",
            "زين؟|CARRY|Explain whether my creatinine result is normal.",
            "طبيعي؟|CARRY|Explain whether my creatinine result is normal.",
            "مرتفع؟|CARRY|Explain whether my creatinine result is high.",
            "هل هذا خطير؟|CARRY|Explain the health significance of my creatinine result.",
            "طيب حقي كم|CARRY|What is my creatinine?",
            // A new biomarker with "and / what about": the previous source scope with the new code
            "and my sodium?|NEW_BIOMARKER|What is my SODIUM?",
            "what about sodium?|NEW_BIOMARKER|What is my SODIUM?",
            "و الصوديوم حقي؟|NEW_BIOMARKER|What is my SODIUM?",
            "وش عن الصوديوم؟|NEW_BIOMARKER|What is my SODIUM?",
            "وعندي الصوديوم؟|NEW_BIOMARKER|What is my SODIUM?",
            // A conjunction or preposition joined to the biomarker word
            "والصوديوم؟|NEW_BIOMARKER|What is my SODIUM?",
            "والسكر؟|NEW_BIOMARKER|What is my glucose?",
            "والكوليسترول حقي؟|NEW_BIOMARKER|What is my cholesterol?",
            "وبالنسبة للهيموغلوبين؟|NEW_BIOMARKER|What is my hemoglobin?",
            "وبالنسبة لـ الصوديوم؟|NEW_BIOMARKER|What is my SODIUM?",
            "و بالنسبة للصوديوم؟|NEW_BIOMARKER|What is my SODIUM?",
            "طيب و الصوديوم؟|NEW_BIOMARKER|What is my SODIUM?",
            "طيب والصوديوم؟|NEW_BIOMARKER|What is my SODIUM?",
            "وللصوديوم؟|NEW_BIOMARKER|What is my SODIUM?",
            // Words that start with و themselves keep their meaning
            "وش يعني الصوديوم؟|NONE|",
            "وزني كم؟|NONE|",
            // Topic switches never inherit
            "what is vitamin D?|NONE|",
            "What is diabetes?|NONE|",
            "What is my hemoglobin?|NONE|",
            "Explain my latest report|NONE|",
            "What is my heart rate?|NONE|",
            "Is it normal to feel tired after exercise?|NONE|",
            "Does hot weather affect blood pressure?|NONE|",
            "ما هو فيتامين د؟|NONE|"})
    void followUpsAfterAPersonalFact(String question, Kind kind, String template) {
        var followUp = resolver.resolve(question, null, creatinineFact);
        assertThat(followUp.kind()).isEqualTo(kind);
        assertThat(followUp.retrievalQuestion()).isEqualTo(template);
        assertThat(followUp.inheritedContextType()).isNull();
    }

    @Test
    void generalEducationScopeCarriesAsGeneralEducation() {
        var education = new PreviousTurn("What is creatinine?",
                new TurnScope("GENERAL", null, List.of("CREATININE"), "NONE", "GENERAL_EXPLANATION"), "Creatinine is…");
        assertThat(resolver.resolve("Why is it important?", null, education).retrievalQuestion()).isEqualTo("Explain creatinine.");
        assertThat(resolver.resolve("and sodium?", null, education).retrievalQuestion()).isEqualTo("What is SODIUM?");
    }

    @Test
    void attachedReportScopeIsInheritedOnlyByGeneralFollowUps() {
        var summary = new PreviousTurn("Explain this report",
                new TurnScope("MEDICAL_REPORT", "rep-a", List.of(), "MEDICAL_REPORT", "FULL_REPORT_SUMMARY"), "Summary");
        var why = resolver.resolve("Why?", "GENERAL", summary);
        assertThat(why.kind()).isEqualTo(Kind.CARRY);
        assertThat(why.reportSummary()).isTrue();
        assertThat(why.inheritedContextType()).isEqualTo("MEDICAL_REPORT");
        assertThat(why.inheritedContextId()).isEqualTo("rep-a");
        var sodium = resolver.resolve("and my sodium?", null, summary);
        assertThat(sodium.inheritedContextId()).isEqualTo("rep-a");
        assertThat(sodium.retrievalQuestion()).isEqualTo("What is my SODIUM?");
        // The request's own attached report wins: nothing is inherited.
        assertThat(resolver.resolve("and my sodium?", "MEDICAL_REPORT", summary).inheritedContextType()).isNull();
        // Its own personal biomarker without "and": that report answers only if it holds the result (caller checks).
        assertThat(resolver.resolve("What is my SODIUM?", null, summary).kind()).isEqualTo(Kind.REPORT_BIOMARKER);
    }

    @Test
    void storedScopeIsUntrusted() {
        var tampered = new PreviousTurn("x", new TurnScope("SOMETHING_ELSE", "rep-x", List.of("NOT_A_CODE", "CREATININE"),
                "MEDICAL_REPORT", "STORED_FACT"), "y");
        var followUp = resolver.resolve("Is that high?", null, tampered);
        assertThat(followUp.canonicalCodes()).containsExactly("CREATININE");
        assertThat(followUp.inheritedContextType()).isNull();
        assertThat(followUp.inheritedContextId()).isNull();
        var nonReportId = new PreviousTurn("x", new TurnScope("SENSOR_READING", "band-1", List.of(), "SENSOR_READING",
                "SOURCE_PROJECTION"), "y");
        var band = resolver.resolve("Is that normal?", null, nonReportId);
        assertThat(band.inheritedContextType()).isEqualTo("SENSOR_READING");
        assertThat(band.inheritedContextId()).isNull();
    }

    @Test
    void olderMessagesWithoutScopeDeriveBiomarkersFromTheStoredQuestion() {
        var old = new PreviousTurn("What is my creatinine?", null, "Your Creatinine: 1.4 mg/dL");
        var followUp = resolver.resolve("Is that high?", null, old);
        assertThat(followUp.kind()).isEqualTo(Kind.CARRY);
        assertThat(followUp.retrievalQuestion()).isEqualTo("Explain whether my creatinine result is high.");
        assertThat(resolver.resolve("Why?", null, new PreviousTurn("Hello", null, "Hi")).kind()).isEqualTo(Kind.CONTEXT_ONLY);
        assertThat(resolver.resolve("Why?", null, null).kind()).isEqualTo(Kind.NONE);
    }

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            "والصوديوم|SODIUM",
            "والسكر|GLUCOSE_UNSPECIFIED",
            "والكوليسترول حقي|TOTAL_CHOLESTEROL",
            "وبالنسبة للهيموغلوبين|HGB",
            "وبالسكر|GLUCOSE_UNSPECIFIED",
            "وللكرياتينين|CREATININE",
            "وش يعني الكرياتينين|CREATININE",
            "كم الصوديوم والبوتاسيوم عندي|SODIUM POTASSIUM",
            "وزني كم|",
            "ولادة|",
            "وظائف الكلى|",
            "وش|",
            "وبالنسبة|"})
    void joinedArabicPrefixesAreRetriedOnlyWhenTheWholeWordDoesNotMatch(String text, String codes) {
        var match = com.repocare.backend.ai.chat.ChatBiomarkerLexicon.match(text);
        assertThat(match.ambiguous()).isFalse();
        assertThat(match.codes()).containsExactlyElementsOf(codes == null ? List.of() : List.of(codes.split(" ")));
    }

    @Test
    void panelWordsWithAndWithoutAJoinedConjunctionStillNameTheirPanel() {
        assertThat(MedicalQuestionProfile.analyze("حلل وظائف الكلى").requestedPanel()).isEqualTo("KFT");
        assertThat(MedicalQuestionProfile.analyze("حلل وظائف الكلى").attachedReportSummaryRequested()).isTrue();
        assertThat(MedicalQuestionProfile.analyze("هل وظائف الكبد سليمة؟").requestedPanel()).isEqualTo("LFT");
        assertThat(MedicalQuestionProfile.analyze("اشرح الدهون ووظائف الكلى").requestedPanel()).isNull();
        assertThat(MedicalQuestionProfile.analyze("اشرح آخر تقرير وصورة الدم").requestedPanel()).isEqualTo("CBC");
        assertThat(MedicalQuestionProfile.analyze("وش وزني؟").personalSource()).isEqualTo("PROFILE");
    }

    @Test
    void ownPersonalBiomarkerAfterAReportScopedTurnAsksForThatReport() {
        var summary = new PreviousTurn("Explain this report",
                new TurnScope("MEDICAL_REPORT", "rep-a", List.of(), "MEDICAL_REPORT", "FULL_REPORT_SUMMARY"), "Summary");
        for (String question : List.of("What is my hemoglobin?", "كم الهيموغلوبين عندي؟", "Is my hemoglobin low?")) {
            var followUp = resolver.resolve(question, null, summary);
            assertThat(followUp.kind()).as(question).isEqualTo(Kind.REPORT_BIOMARKER);
            assertThat(followUp.inheritedContextId()).isEqualTo("rep-a");
            assertThat(followUp.canonicalCodes()).containsExactly("HGB");
            assertThat(followUp.retrievalQuestion()).isNull();
        }
        // Latest wording, an attached request or a non-report previous turn: no inheritance.
        assertThat(resolver.resolve("What is my latest hemoglobin?", null, summary).kind()).isEqualTo(Kind.NONE);
        assertThat(resolver.resolve("كم آخر هيموغلوبين عندي؟", null, summary).kind()).isEqualTo(Kind.NONE);
        // Q7b (changed row, was NONE): a term question right after a report-scoped turn asks about that report; the
        // caller answers from it only when it holds the result, otherwise with general education.
        var term = resolver.resolve("What is hemoglobin?", null, summary);
        assertThat(term.kind()).isEqualTo(Kind.REPORT_TERM);
        assertThat(term.inheritedContextId()).isEqualTo("rep-a");
        assertThat(term.canonicalCodes()).containsExactly("HGB");
        assertThat(resolver.resolve("What is my hemoglobin?", "MEDICAL_REPORT", summary).kind()).isEqualTo(Kind.NONE);
        assertThat(resolver.resolve("What is my hemoglobin?", null, creatinineFact).kind()).isEqualTo(Kind.NONE);
    }

    @Test
    void clarificationRepliesCombineWithThePreviousQuestion() {
        var report = new PreviousTurn("اشرح لي آخر تقرير", null, "أي نتيجة أو موضوع صحي تقصد؟");
        var cbc = resolver.resolve("CBC", null, report);
        assertThat(cbc.kind()).isEqualTo(Kind.CLARIFICATION_REPLY);
        assertThat(cbc.question()).isEqualTo("اشرح لي آخر تقرير CBC");
        assertThat(MedicalQuestionProfile.analyze(cbc.question()).requestedPanel()).isEqualTo("CBC");
        var result = new PreviousTurn("What is my result?", null, "Which result or health topic are you referring to?");
        var hemoglobin = resolver.resolve("hemoglobin", null, result);
        assertThat(hemoglobin.kind()).isEqualTo(Kind.CLARIFICATION_REPLY);
        assertThat(hemoglobin.question()).isEqualTo("What is my result? hemoglobin");
        // A complete new question after a clarification stands on its own.
        assertThat(resolver.resolve("What is my hemoglobin?", null, result).kind()).isEqualTo(Kind.NONE);
        // Without a clarification it is a topic switch.
        assertThat(resolver.resolve("hemoglobin", null, creatinineFact).kind()).isEqualTo(Kind.NONE);
    }

    @Test
    void conversationContextIsCappedAssistantFirstThenUser() {
        var preparation = new ResponseContextPreparationService(mock(PersonalContextRetrievalService.class), new ObjectMapper());
        var history = List.of(
                new ConversationHistoryMessage("USER", "u".repeat(1000)),
                new ConversationHistoryMessage("ASSISTANT", "a".repeat(1000)),
                new ConversationHistoryMessage("USER", "v".repeat(1000)),
                new ConversationHistoryMessage("ASSISTANT", "b".repeat(1000)));
        var turns = preparation.conversationContext(history, List.of(), null);
        // Both assistant texts are dropped first; then the oldest user text is shortened.
        assertThat(turns).extracting(t -> t.role()).containsExactly("USER", "USER");
        assertThat(turns.stream().mapToInt(t -> t.text().length()).sum())
                .isLessThanOrEqualTo(ResponseContextPreparationService.MAX_CONVERSATION_CONTEXT_CHARACTERS);
        assertThat(turns.get(0).text()).startsWith("uuu").endsWith("…");
        assertThat(turns.get(1).text()).isEqualTo("v".repeat(1000));
        assertThat(preparation.conversationContext(List.of(), List.of(), null)).isEmpty();
    }
}
