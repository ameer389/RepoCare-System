package com.repocare.backend.report.extraction;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NativeTextQualityGateTests {

    private final NativeTextQualityGate gate = new NativeTextQualityGate(
            new MedicalReportExtractionProperties(null, null, null, null, null, null, null));

    @Test
    void rejectsNullBlankWhitespaceTinyAndLowMeaningText() {
        assertThat(gate.isUsable(null)).isFalse();
        assertThat(gate.isUsable("")).isFalse();
        assertThat(gate.isUsable(" \r\n\t ")).isFalse();
        assertThat(gate.isUsable("short text")).isFalse();
        assertThat(gate.isUsable("---- ---- //// .... (((( )))) ==== ++++ ~~~~ !!!!")).isFalse();
    }

    @Test
    void acceptsOrdinaryReportLikeAndUnicodeTextWithoutPanelKeywords() {
        assertThat(gate.isUsable("Patient 12345\nSample date 2026-06-20\nResult value 14.2 units verified by laboratory."))
                .isTrue();
        assertThat(gate.isUsable("المريض ١٢٣٤٥\nنتيجة المختبر ١٤٢\nتاريخ العينة ٢٠٢٦-٠٦-٢٠ بيانات واضحة كافية"))
                .isTrue();
    }

    @Test
    void rejectsExcessiveInvalidControlCharactersButAllowsExtractionWhitespace() {
        String validText = "Patient 12345\nSample date\t2026-06-20\rResult value 14.2 units verified by laboratory.";
        assertThat(gate.isUsable(validText)).isTrue();

        String controlHeavy = "Patient 12345 sample date 2026 result value 14.2 units verified" + "\u0000".repeat(20);
        assertThat(gate.isUsable(controlHeavy)).isFalse();
    }

    @Test
    void rejectsExcessiveUnicodeReplacementCharacters() {
        String replacementHeavy = "Patient 12345 sample date 2026 result value 14.2 units verified" + "\uFFFD".repeat(20);

        assertThat(gate.isUsable(replacementHeavy)).isFalse();
    }
}
