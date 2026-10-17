package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.repocare.backend.ai.context.PersonalContextRetrievalService;
import com.repocare.backend.ai.context.PersonalContextStatus;
import com.repocare.backend.ai.context.RetrievedPersonalContext;
import com.repocare.backend.ai.embedding.EmbeddingProvider;
import com.repocare.backend.ai.embedding.EmbeddingResult;
import com.repocare.backend.ai.knowledge.mayo.persistence.MayoVectorKnowledgeRepository;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class LabInterpretationSourceTests {
    private static final AuthenticatedFirebasePrincipal OWNER =
            new AuthenticatedFirebasePrincipal("synthetic-owner", null, null, false);
    private final PersonalContextRetrievalService personal = mock(PersonalContextRetrievalService.class);
    private final EmbeddingProvider embeddings = mock(EmbeddingProvider.class);
    private final MayoVectorKnowledgeRepository vectors = mock(MayoVectorKnowledgeRepository.class);
    private final HybridRetrievalManager manager = new HybridRetrievalManager(personal, embeddings, vectors);

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Why is my two-hour after-meal sugar high?|GLUCOSE_POSTPRANDIAL_2H|HYBRID",
            "Explain my two-hour after-meal sugar result|GLUCOSE_POSTPRANDIAL_2H|HYBRID",
            "What is my two-hour after-meal sugar result?|GLUCOSE_POSTPRANDIAL_2H|PERSONAL_ONLY",
            "Why is my fasting glucose high after a meal?|GLUCOSE_FASTING|HYBRID",
            "What does my low random glucose mean after a meal?|GLUCOSE_RANDOM|HYBRID",
            "Why is my fasting glucose high?|GLUCOSE_FASTING|HYBRID",
            "Why is my random glucose high?|GLUCOSE_RANDOM|HYBRID",
            "ليش السكر بعد الاكل بساعتين عندي مرتفع؟|GLUCOSE_POSTPRANDIAL_2H|HYBRID"
    })
    void labPurposeWinsOverIncidentalMealWording(String question, String code, RetrievalMode mode) {
        assertThat(MedicalQuestionProfile.analyze(question).canonicalBiomarkers()).containsExactly(code);
        var report = RetrievedPersonalContext.available("MEDICAL_REPORT", "owned-report", "synthetic", "test");
        when(personal.retrieveLatestMedicalReport(OWNER)).thenReturn(report);
        stubMayo();
        var result = manager.retrieve(new RetrievalRequest(OWNER, question, null, null));
        assertThat(result.mode()).isEqualTo(mode);
        assertThat(result.personalContexts()).containsExactly(report);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        if (mode == RetrievalMode.PERSONAL_ONLY) verifyNoInteractions(embeddings, vectors);
        else verify(embeddings, atLeastOnce()).embed(argThat(q -> !q.contains("synthetic-owner")
                && !q.contains("owned-report") && !q.contains("my ") && !q.contains("high")));
    }

    @Test
    void interposedArabicPersonalWordingMustRetainTheTwoHourSubtype() {
        // Keep this acceptance assertion visible if the approved lexicon cannot identify the subtype.
        String question = "ليش السكر عندي بعد الأكل بساعتين مرتفع؟";
        assertThat(MedicalQuestionProfile.analyze(question).canonicalBiomarkers())
                .containsExactly("GLUCOSE_POSTPRANDIAL_2H");
        var report = RetrievedPersonalContext.available("MEDICAL_REPORT", "owned-report", "synthetic", "test");
        when(personal.retrieveLatestMedicalReport(OWNER)).thenReturn(report);
        stubMayo();
        assertThat(manager.retrieve(new RetrievalRequest(OWNER, question, null, null)).personalContexts())
                .containsExactly(report);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"What was my latest meal analysis?", "Explain my meal analysis",
            "Explain glucose in my meal analysis", "Explain glucose in my recorded meal"})
    void genuineMealRequestsPreserveTheirUnsupportedSource(String question) {
        var meal = RetrievedPersonalContext.unsupported("MEAL_ANALYSIS", null, "Meal analysis", "Not implemented.");
        when(personal.retrieveMealAnalysis(OWNER, null)).thenReturn(meal);
        stubMayo();
        var result = manager.retrieve(new RetrievalRequest(OWNER, question, null, null));
        assertThat(result.personalContexts()).containsExactly(meal);
        assertThat(meal.status()).isEqualTo(PersonalContextStatus.UNSUPPORTED);
        verify(personal).retrieveMealAnalysis(OWNER, null);
        verifyNoMoreInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"How is a two-hour after-meal sugar reading different?",
            "Why does glucose change after a meal?"})
    void generalMealRelatedExplanationsDoNotReadAnyPersonalSource(String question) {
        stubMayo();
        assertThat(manager.retrieve(new RetrievalRequest(OWNER, question, null, null)).mode())
                .isEqualTo(RetrievalMode.MAYO_ONLY);
        verifyNoInteractions(personal);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MEAL_ANALYSIS", "MEDICAL_REPORT"})
    void explicitResourceContextAlwaysWins(String type) {
        var context = type.equals("MEAL_ANALYSIS")
                ? RetrievedPersonalContext.unsupported(type, "explicit", "Meal analysis", "Not implemented.")
                : RetrievedPersonalContext.available(type, "explicit", "Report", "synthetic");
        if (type.equals("MEAL_ANALYSIS")) when(personal.retrieveMealAnalysis(OWNER, "explicit")).thenReturn(context);
        else when(personal.retrieveMedicalReport(OWNER, "explicit")).thenReturn(context);
        stubMayo();
        var result = manager.retrieve(new RetrievalRequest(OWNER,
                "Why is my two-hour after-meal sugar high?", type, "explicit"));
        assertThat(result.mode()).isEqualTo(RetrievalMode.HYBRID);
        assertThat(result.personalContexts()).containsExactly(context);
        if (type.equals("MEAL_ANALYSIS")) verify(personal).retrieveMealAnalysis(OWNER, "explicit");
        else verify(personal).retrieveMedicalReport(OWNER, "explicit");
        verifyNoMoreInteractions(personal);
    }

    @Test
    void reportAuthorizationFailureNeverFallsBackToMealsOrMayo() {
        when(personal.retrieveLatestMedicalReport(OWNER)).thenThrow(new SecurityException("synthetic rejection"));
        assertThatThrownBy(() -> manager.retrieve(new RetrievalRequest(OWNER,
                "Why is my two-hour after-meal sugar high?", null, null))).isInstanceOf(SecurityException.class);
        verify(personal).retrieveLatestMedicalReport(OWNER);
        verifyNoMoreInteractions(personal);
        verifyNoInteractions(embeddings, vectors);
    }

    private void stubMayo() {
        when(embeddings.embed(anyString())).thenReturn(new EmbeddingResult("synthetic", 1536, new double[1536]));
        when(vectors.findNearest(any(double[].class), anyInt())).thenReturn(List.of());
    }
}
