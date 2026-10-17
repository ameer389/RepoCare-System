package com.repocare.backend.ai.retrieval;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.ai.AiProvider;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import java.util.stream.Stream;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.mockito.ArgumentCaptor;

class SelectiveBilingualPrivacyTests {
    private final AiProvider provider = mock(AiProvider.class);
    private final SelectiveIntentUnderstandingService service =
            new SelectiveIntentUnderstandingService(provider, new ObjectMapper(), true);

    static Stream<String> codes() { return new BiomarkerCatalog().all().stream().map(d -> d.code()); }

    @ParameterizedTest @MethodSource("codes")
    void semanticValidationUsesEveryAuthoritativeCodeWithoutADuplicateInventory(String code) {
        when(provider.generateText(anyString(), anyString())).thenReturn(json(code));
        var outcome = service.understand("Could you unpack this unknown analyte?",
                MedicalQuestionProfile.analyze("Could you unpack this unknown analyte?"), false, RetrievalMode.NONE);
        assertThat(outcome.accepted()).isTrue();
        assertThat(outcome.profile().canonicalBiomarkers()).containsExactly(code);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "اشرح مؤشر غير معروف رقم التقرير خاص١٢٣ وقيمته ١٣٫٥|خاص١٢٣|١٣٫٥",
            "اشرح مؤشر غير معروف معرف المريض خاص۱۲۳ وقيمته ۱۲٫۵|خاص۱۲۳|۱۲٫۵",
            "Explain an unknown analyte report-private-123 at 13.5 mg/dL a@b.com|report-private-123|13.5"
    })
    void minimizationRedactsArabicAndEnglishIdentifiersAndNumericalClaims(String question, String identifier, String number) {
        when(provider.generateText(anyString(), anyString())).thenReturn(json("MCV"));
        service.understand(question, MedicalQuestionProfile.analyze(question), false, RetrievalMode.NONE);
        var prompt = ArgumentCaptor.forClass(String.class);
        verify(provider).generateText(anyString(), prompt.capture());
        assertThat(prompt.getValue()).contains("[redacted]", "[value]")
                .doesNotContain(identifier, number, "a@b.com");
    }

    private String json(String code) {
        return "{\"intent\":\"DEFINITION\",\"canonicalBiomarkers\":[\"" + code
                + "\"],\"broadMedicalTopic\":null,\"personalRequested\":false,\"mayoRequested\":true,"
                + "\"comparison\":false,\"refersToPreviousContext\":false,\"essentialAmbiguity\":false,"
                + "\"requiresClarification\":false,\"retrievalConcept\":null}";
    }
}
