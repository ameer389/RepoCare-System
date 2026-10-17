package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import com.repocare.backend.ai.chat.ConversationQuestionResolver;
import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.history.ConversationHistoryMessage;
import com.repocare.backend.ai.knowledge.mayo.MayoSourceDocument;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoKnowledgeSearchResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class RoutingMismatchSafetyTests {
    private static final AuthenticatedFirebasePrincipal OWNER =
            new AuthenticatedFirebasePrincipal("synthetic-owner", null, null, false);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embeddings = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository vectors = mock(MayoVectorKnowledgeRepository.class);
    private final HybridRetrievalManager manager = new HybridRetrievalManager(personal, embeddings, vectors);

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "ALC explained simply|LYMPH_ABS",
            "ما دلالة ارتفاع ناقلة غاما غلوتاميل؟|GGT",
            "وش يدل عليه معدل ترشيح الكلى المقدر؟|EGFR",
            "ما فائدة الكوليسترول عالي الكثافة؟|HDL_C",
            "What counts as cholesterol outside HDL?|NON_HDL_C",
            "How is a two-hour after-meal sugar reading different?|GLUCOSE_POSTPRANDIAL_2H",
            "Can LDL be explained?|LDL_C",
            "وش فائدة الكوليسترول غير عالي الكثافة؟|NON_HDL_C",
            "Explain 2-hour after-meal glucose|GLUCOSE_POSTPRANDIAL_2H"
    })
    void explanationVocabularyKeepsExactIdentityWithoutReadingPersonalData(String question, String code) {
        assertThat(ChatBiomarkerLexicon.match(question).codes()).containsExactly(code);
        stubMayo();
        assertThat(manager.retrieve(new RetrievalRequest(OWNER, question, null, null)).mode())
                .isEqualTo(RetrievalMode.MAYO_ONLY);
        verify(embeddings, atLeastOnce()).embed(anyString());
        verify(vectors, atLeastOnce()).findNearest(any(double[].class), anyInt());
        verifyNoInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ناقلة غاما غلوتاميل", "معدل ترشيح الكلى المقدر", "الكوليسترول عالي الكثافة",
            "cholesterol outside HDL", "two-hour after-meal sugar", "2 hour after meal glucose"})
    void newIdentityAliasesSelectOnlyRequestedStoredFactsWithoutMayo(String alias) {
        String question = "What is my " + alias + " result?";
        var code = ChatBiomarkerLexicon.match(question).codes();
        assertThat(code).hasSize(1);
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "owned", "synthetic", "test");
        when(personal.retrieveLatestMedicalReport(OWNER)).thenReturn(context);
        var result = manager.retrieve(new RetrievalRequest(OWNER, question, null, null));
        assertThat(result.mode()).isEqualTo(RetrievalMode.PERSONAL_ONLY);
        assertThat(result.personalContexts()).containsExactly(context);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embeddings, vectors);
    }

    @ParameterizedTest
    @ValueSource(strings = {"كيف أستعد لتحليل دم عام؟", "How should I prepare for a blood test?",
            "Why are blood tests ordered?"})
    void genericMedicalQuestionsRetainRoutingButCannotSelectEvidenceWithoutATestIdentity(String question) {
        stubMayo();
        when(vectors.findNearest(any(double[].class), anyInt())).thenReturn(List.of(
                new MayoKnowledgeSearchResult("synthetic-alt", "MAYO", MayoSourceDocument.INTERPRETIVE,
                        "v1", "ALT", "ALT", "PATIENT_PREPARATION", 1, 1, 1, "ALT", null,
                        "ALT blood test preparation information.", "synthetic-hash", 0.1)));
        var result = manager.retrieve(new RetrievalRequest(OWNER, question, null, null));
        assertThat(result.mode()).isEqualTo(RetrievalMode.MAYO_ONLY);
        assertThat(result.mayoKnowledge()).isEmpty();
        verifyNoInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"And what if it is below the range?", "What if it is above range?"})
    void rangeFollowUpsRequireOneUserAntecedentAndKeepOwnedContext(String question) {
        var resolver = new ConversationQuestionResolver();
        assertThat(resolver.resolve(question, List.of()).requiresClarification()).isTrue();
        assertThat(resolver.resolve(question, List.of(new ConversationHistoryMessage("USER", "ALT and AST")))
                .requiresClarification()).isTrue();
        assertThat(resolver.resolve(question, List.of(new ConversationHistoryMessage("ASSISTANT", "ALT")))
                .requiresClarification()).isTrue();
        var resolution = resolver.resolve(question, List.of(
                new ConversationHistoryMessage("USER", "My ALT result 999 in report-private")));
        assertThat(resolution.requiresClarification()).isFalse();
        assertThat(resolution.retrievalQuestion()).contains("my ALT result").doesNotContain("999", "private");
        var context = RetrievedPersonalContext.available("MEDICAL_REPORT", "explicit", "synthetic", "test");
        when(personal.retrieveMedicalReport(OWNER, "explicit")).thenReturn(context);
        stubMayo();
        assertThat(manager.retrieve(new RetrievalRequest(OWNER, resolution.retrievalQuestion(),
                "MEDICAL_REPORT", "explicit")).mode()).isEqualTo(RetrievalMode.HYBRID);
        verify(personal).retrieveMedicalReport(OWNER, "explicit");
        verifyNoMoreInteractions(personal);
        verify(embeddings, atLeastOnce()).embed(argThat(q -> !q.contains("999") && !q.contains("private")));
    }

    @Test
    void indirectDescriptionsNeverGuessRdwSubtypeOrAnAbsoluteNeutrophilCount() {
        assertThat(ChatBiomarkerLexicon.match("Why would red-cell sizes vary so much?").codes()).isEmpty();
        assertThat(ChatBiomarkerLexicon.match("وش يعني العدد الفعلي للعدلات؟").codes()).isEmpty();
        assertThat(ChatBiomarkerLexicon.match("after meal sugar").codes()).isEmpty();
        assertThat(ChatBiomarkerLexicon.match("fasting glucose").codes()).containsExactly("GLUCOSE_FASTING");
        assertThat(ChatBiomarkerLexicon.match("random glucose").codes()).containsExactly("GLUCOSE_RANDOM");
    }

    private void stubMayo() {
        when(embeddings.embed(anyString())).thenReturn(new EmbeddingResult("synthetic", 1536, new double[1536]));
        when(vectors.findNearest(any(double[].class), anyInt())).thenReturn(List.of());
    }
}
