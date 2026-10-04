package com.repocare.backend.ai.knowledge.mayo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class MayoPageCleanerTests {

    private final MayoPageCleaner cleaner = new MayoPageCleaner();

    @Test
    void preservesMedicalTextNumericValuesComparatorsUnitsAndRanges() {
        List<MayoPage> pages = cleaner.cleanPages(List.of(new MayoPage(
                1,
                """
                DHVD 1,25-Dihydroxyvitamin D, Serum
                8822
                Reference Values:
                ALT 32 U/L
                Reference Values 7-55 U/L
                Creatinine 0.9 mg/dL
                < 2.0
                """)));

        String text = pages.get(0).text();
        assertThat(text).contains("ALT 32 U/L");
        assertThat(text).contains("Reference Values 7-55 U/L");
        assertThat(text).contains("Creatinine 0.9 mg/dL");
        assertThat(text).contains("< 2.0");
    }

    @Test
    void removesExplicitMayoFootersAndPageLabelsButPreservesOrdinaryContent() {
        List<MayoPage> cleaned = cleaner.cleanPages(List.of(
                new MayoPage(1, """
                        DHVD 1,25-Dihydroxyvitamin D, Serum
                        8822
                        Clinical Information:
                        ALT is used.
                        Current as of September 4, 2026 12:55 am CDT 800-533-1710 or 507-266-5700 or mayocliniclabs.com Page 1
                        """),
                new MayoPage(2, """
                        Reference Values:
                        7-55 U/L
                        Page 2
                        """),
                new MayoPage(3, """
                        Specimen Requirements:
                        Creatinine is used.
                        Current Cas Aof SIeptember 4, 2026 12:52 am CDT 800-533-1710 or 507-266-5700 or mayocliniclabs.com Page 960
                        """)));

        assertThat(cleaned).extracting(MayoPage::text)
                .allSatisfy(text -> {
                    assertThat(text).doesNotContain("mayocliniclabs.com Page");
                    assertThat(text).doesNotContain("Page 2");
                });
        assertThat(cleaned.get(0).text()).contains("ALT is used.");
        assertThat(cleaned.get(2).text()).contains("Creatinine is used.");
    }

    @Test
    void removesMayoFooterWithoutDependingOnSeptember() {
        List<MayoPage> cleaned = cleaner.cleanPages(List.of(new MayoPage(
                123,
                """
                Clinical Information:
                Useful medical content.
                Current as of October 10, 2026 12:55 am CDT 800-533-1710 or 507-266-5700 or mayocliniclabs.com Page 123
                """)));

        assertThat(cleaned.get(0).text()).contains("Clinical Information:");
        assertThat(cleaned.get(0).text()).contains("Useful medical content.");
        assertThat(cleaned.get(0).text()).doesNotContain("mayocliniclabs.com Page 123");
    }

    @Test
    void removesStackedExplicitPageLabelAfterMayoFooterIsRemoved() {
        List<MayoPage> cleaned = cleaner.cleanPages(List.of(new MayoPage(
                123,
                """
                Clinical Information:
                Useful medical content.
                Page 123
                Current as of October 10, 2026 12:55 am CDT 800-533-1710 or 507-266-5700 or mayocliniclabs.com Page 123
                """)));

        assertThat(cleaned.get(0).text()).isEqualTo("""
                Clinical Information:
                Useful medical content.
                """.strip());
    }

    @Test
    void preservesAmbiguousBareNumericEdgeLines() {
        List<MayoPage> cleaned = cleaner.cleanPages(List.of(
                new MayoPage(976, """
                        Transport Temperature:
                        Frozen
                        6345
                        """),
                new MayoPage(1826, """
                        43
                        Clinical References:
                        Reference content.
                        """)));

        assertThat(cleaned.get(0).text()).contains("6345");
        assertThat(cleaned.get(1).text()).contains("43");
    }
}
