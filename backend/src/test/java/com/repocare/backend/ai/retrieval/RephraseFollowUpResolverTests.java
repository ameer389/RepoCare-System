package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.chat.RephraseRequests;
import com.repocare.backend.ai.response.ResponseStyle;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver.FollowUp;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver.Kind;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver.PreviousTurn;
import com.repocare.backend.ai.retrieval.FollowUpScopeResolver.TurnScope;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** E3: the deterministic REPHRASE fallback and its single entry point (no data reads, no provider). */
class RephraseFollowUpResolverTests {
    private final FollowUpScopeResolver resolver = new FollowUpScopeResolver();
    private final PreviousTurn creatinineFact = new PreviousTurn("What is my creatinine?",
            new TurnScope("GENERAL", null, List.of("CREATININE"), "MEDICAL_REPORT", "STORED_FACT"), "Your Creatinine: 1.4 mg/dL");
    private final PreviousTurn cholesterolEducation = new PreviousTurn("What is cholesterol?",
            new TurnScope("GENERAL", null, List.of("TOTAL_CHOLESTEROL"), "NONE", "GENERAL_EXPLANATION"),
            "Cholesterol is a fat-like substance.");

    @ParameterizedTest(name = "[{index}] {0} -> {1}")
    @CsvSource(delimiter = '|', quoteCharacter = '"', value = {
            // The Phase A follow-ups
            "explain it more simply|SIMPLER",
            "simpler please|SIMPLER",
            "in short|SHORTER",
            "can you summarize that|SHORTER",
            "ELI5|SIMPLER",
            "explain more|MORE_DETAIL",
            "اشرحها بشكل أبسط|SIMPLER",
            "باختصار|SHORTER",
            "بسطها لي|SIMPLER",
            "وضحها بكلام أسهل|SIMPLER",
            "اختصر|SHORTER",
            "يعني باختصار وش السالفة؟|SHORTER",
            "وضح أكثر|MORE_DETAIL",
            // Other members of the approved pattern lists
            "In simpler words please.|SIMPLER",
            "make it easier|SIMPLER",
            "explain like I'm 5|SIMPLER",
            "briefly|SHORTER",
            "sum it up|SHORTER",
            "make it shorter|SHORTER",
            "TL;DR|SHORTER",
            "tell me more|MORE_DETAIL",
            "in more detail|MORE_DETAIL",
            "Could you elaborate?|MORE_DETAIL",
            "ممكن تشرحها بطريقة أبسط؟|SIMPLER",
            "بكلام أبسط|SIMPLER",
            "لخصها لي|SHORTER",
            "وش الخلاصة؟|SHORTER",
            "بشكل مختصر|SHORTER",
            "اشرح لي بالتفصيل|MORE_DETAIL",
            "طيب فصلها لي|MORE_DETAIL",
            "زدني|MORE_DETAIL"})
    void everyApprovedPhraseIsARephraseWithItsStyleAfterAnAnswer(String message, ResponseStyle style) {
        assertThat(RephraseRequests.detect(message)).contains(style);
        var personal = resolver.resolve(message, null, creatinineFact);
        assertThat(personal.kind()).isEqualTo(Kind.REPHRASE);
        assertThat(personal.responseStyle()).isEqualTo(style);
        assertThat(personal.canonicalCodes()).containsExactly("CREATININE");
        var general = resolver.resolve(message, null, cholesterolEducation);
        assertThat(general.kind()).isEqualTo(Kind.REPHRASE);
        assertThat(general.canonicalCodes()).containsExactly("TOTAL_CHOLESTEROL");
        // The question routed again is the earlier question itself, never the follow-up.
        assertThat(general.question()).isEqualTo("What is cholesterol?");
    }

    @ParameterizedTest
    @ValueSource(strings = {"باختصار وش الكوليسترول", "in short, what is LDL?", "explain more about diabetes",
            "Summarize this report", "لخص آخر تحاليلي", "simplify my latest report", "explain", "short", "why?"})
    void aMessageWithItsOwnSubjectOrAnotherShapeIsNotARephrase(String message) {
        assertThat(RephraseRequests.detect(message)).isEmpty();
        assertThat(resolver.resolve(message, null, creatinineFact).kind()).isNotEqualTo(Kind.REPHRASE);
    }

    @Test
    void aStoredValueLineAskedShorterStaysTheValueAndOtherwiseBecomesItsInterpretation() {
        FollowUp shorter = resolver.resolve("in short", null, creatinineFact);
        assertThat(shorter.question()).isEqualTo("What is my creatinine?");
        FollowUp simpler = resolver.resolve("simpler please", null, creatinineFact);
        assertThat(simpler.question()).isEqualTo("Explain my creatinine result.");
        FollowUp more = resolver.resolve("وضح أكثر", null, creatinineFact);
        assertThat(more.question()).isEqualTo("Explain my creatinine result.");
    }

    @Test
    void theReportScopeIsReusedForTheOwnershipCheckAndASummaryKeepsItsFlag() {
        var interpretation = new PreviousTurn("Is that high?", new TurnScope("MEDICAL_REPORT", "rep-a",
                List.of("CREATININE"), "MEDICAL_REPORT", "PERSONAL_INTERPRETATION"), "Your creatinine is above the range.",
                "Is that high?");
        FollowUp carried = resolver.resolve("اشرحها بشكل أبسط", null, interpretation);
        assertThat(carried.inheritedContextType()).isEqualTo("MEDICAL_REPORT");
        assertThat(carried.inheritedContextId()).isEqualTo("rep-a");
        // "Is that high?" does not name the biomarker: a fixed template routes the same codes.
        assertThat(carried.question()).isEqualTo("Explain whether my creatinine result is high.");

        var summary = new PreviousTurn("Explain this report", new TurnScope("MEDICAL_REPORT", "rep-a", List.of(),
                "MEDICAL_REPORT", "FULL_REPORT_SUMMARY"), "Summary");
        FollowUp again = resolver.resolve("in short", null, summary);
        assertThat(again.reportSummary()).isTrue();
        assertThat(again.inheritedContextId()).isEqualTo("rep-a");
        assertThat(again.rephraseAvailable()).isTrue();
    }

    @Test
    void nothingToRephraseWithoutAnAnswerOrAfterAClarificationOrASafetyAnswer() {
        assertThat(resolver.resolve("simpler please", null, null).rephraseAvailable()).isFalse();
        assertThat(resolver.resolve("simpler please", null, null).kind()).isEqualTo(Kind.REPHRASE);
        var clarification = new PreviousTurn("What is my result?", new TurnScope("GENERAL", null, List.of(), "NONE",
                "CLARIFICATION"), "Which result or health topic are you referring to?");
        assertThat(resolver.resolve("باختصار", null, clarification).rephraseAvailable()).isFalse();
        var safety = new PreviousTurn("I have chest pain right now", new TurnScope("GENERAL", null, List.of(), "NONE",
                "SAFETY", null, "EMERGENCY"), "What you describe may need urgent help.");
        assertThat(resolver.resolve("explain more", null, safety).rephraseAvailable()).isFalse();
        // A typed report name is never forwarded: no root question, nothing to rephrase.
        var named = new PreviousTurn("cbc4", new TurnScope("GENERAL", null, List.of(), "NONE", "GENERAL_EXPLANATION"),
                "Summary", null);
        assertThat(resolver.resolve("in short", null, named).rephraseAvailable()).isFalse();
        // With an attachment and no answer yet, the message routes as a question about the attachment.
        assertThat(resolver.resolve("explain it more simply", "MEDICAL_REPORT", "rep-a", null).kind()).isEqualTo(Kind.NONE);
    }

    @Test
    void aChainOfRephrasesKeepsTheFirstQuestionAndScope() {
        var rephrased = new PreviousTurn("simpler please", new TurnScope("GENERAL", null, List.of(), "NONE",
                "GENERAL_EXPLANATION", "SIMPLER", null), "Diabetes means too much sugar in the blood.", "What is diabetes?");
        FollowUp evenSimpler = resolver.resolve("بسطها لي", null, rephrased);
        assertThat(evenSimpler.rephraseAvailable()).isTrue();
        assertThat(evenSimpler.question()).isEqualTo("What is diabetes?");
        assertThat(evenSimpler.inheritedContextType()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"why?", "ليش؟", "explain more", "وضح أكثر", "طيب وش أسوي؟", "what should I do?",
            "Is it serious?", "طيب وش يعني هذا؟", "in short"})
    void followUpsWithoutTheirOwnSubject(String message) {
        assertThat(FollowUpScopeResolver.withoutOwnSubject(message)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"what is cholesterol?", "وش هو الكوليسترول؟", "What is my creatinine?", "Explain my latest report",
            "What are my band readings?", "what is MVC?", "What is diabetes?", "what should I do about my diabetes?"})
    void followUpsWithTheirOwnSubject(String message) {
        assertThat(FollowUpScopeResolver.withoutOwnSubject(message)).isFalse();
    }
}
