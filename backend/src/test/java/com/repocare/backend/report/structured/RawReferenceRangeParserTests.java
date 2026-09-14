package com.repocare.backend.report.structured;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.report.rules.BiologicalSex;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.rules.ReferenceRange;
import org.junit.jupiter.api.Test;

class RawReferenceRangeParserTests {

    private final RawReferenceRangeParser parser = new RawReferenceRangeParser();

    @Test
    void parsesSupportedReferenceSyntaxWithoutMedicalRepair() {
        ReferenceRange range = parser.parse("13 - 17", "g/dL").orElseThrow();
        assertThat(range.minimum()).isEqualByComparingTo("13");
        assertThat(range.maximum()).isEqualByComparingTo("17");
        assertThat(range.rule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(range.source()).isEqualTo(ReferenceSource.REPORT);
        assertThat(range.unit()).isEqualTo("g/dL");
        assertThat(range.rawRange()).isEqualTo("13 - 17");

        assertRule("< 200", ReferenceRule.LT);
        assertRule("<= 200", ReferenceRule.LTE);
        assertRule("> 40", ReferenceRule.GT);
        assertRule(">= 60", ReferenceRule.GTE);
        ReferenceRange upTo = parser.parse("Up To 0.2", "mg/dL").orElseThrow();
        assertThat(upTo.minimum()).isNull();
        assertThat(upTo.maximum()).isEqualByComparingTo("0.2");
        assertThat(upTo.rule()).isEqualTo(ReferenceRule.LTE);
        assertThat(upTo.source()).isEqualTo(ReferenceSource.REPORT);
        assertThat(upTo.rawRange()).isEqualTo("Up To 0.2");
    }

    @Test
    void rejectsAmbiguousOrUnsupportedReferenceSyntax() {
        assertThat(parser.parse("5,10 - 6,10", "mg/dL")).isEmpty();
        assertThat(parser.parse("about 13 to 17", "g/dL")).isEmpty();
        assertThat(parser.parse("up around 0.2", "mg/dL")).isEmpty();
        assertThat(parser.parse("normal", "g/dL")).isEmpty();
    }

    @Test
    void selectsNarrowSexSpecificReportReferenceOnlyWithKnownSex() {
        ReferenceRange male = parser.parse("Male: <45, Female: <35", "U/L", new DemographicContext(35, BiologicalSex.MALE)).orElseThrow();
        assertThat(male.maximum()).isEqualByComparingTo("45");
        assertThat(male.rule()).isEqualTo(ReferenceRule.LT);
        assertThat(male.source()).isEqualTo(ReferenceSource.REPORT);
        assertThat(male.rawRange()).isEqualTo("Male: <45, Female: <35");

        ReferenceRange female = parser.parse("Male: <45, Female: <35", "U/L", new DemographicContext(35, BiologicalSex.FEMALE)).orElseThrow();
        assertThat(female.maximum()).isEqualByComparingTo("35");
        assertThat(female.rule()).isEqualTo(ReferenceRule.LT);
        assertThat(female.source()).isEqualTo(ReferenceSource.REPORT);

        assertThat(parser.parse("Male: <45, Female: <35", "U/L", new DemographicContext(35, null))).isEmpty();
        assertThat(parser.parse("Male: <45", "U/L", new DemographicContext(35, BiologicalSex.MALE))).isEmpty();
        assertThat(parser.parse("Male range is below 45, Female: <35", "U/L", new DemographicContext(35, BiologicalSex.MALE))).isEmpty();
    }

    @Test
    void selectsSexSpecificRangeReferencesOnlyWithKnownSex() {
        ReferenceRange male = parser.parse("Male: 0.7-1.3, Female: 0.6-1.1", "mg/dL", new DemographicContext(35, BiologicalSex.MALE)).orElseThrow();
        assertThat(male.minimum()).isEqualByComparingTo("0.7");
        assertThat(male.maximum()).isEqualByComparingTo("1.3");
        assertThat(male.rule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(male.source()).isEqualTo(ReferenceSource.REPORT);
        assertThat(male.rawRange()).isEqualTo("Male: 0.7-1.3, Female: 0.6-1.1");

        ReferenceRange female = parser.parse("Male: 0.7-1.3, Female: 0.6-1.1", "mg/dL", new DemographicContext(35, BiologicalSex.FEMALE)).orElseThrow();
        assertThat(female.minimum()).isEqualByComparingTo("0.6");
        assertThat(female.maximum()).isEqualByComparingTo("1.1");
        assertThat(female.rule()).isEqualTo(ReferenceRule.RANGE);
        assertThat(female.source()).isEqualTo(ReferenceSource.REPORT);

        assertThat(parser.parse("Male: 0.7-1.3, Female: 0.6-1.1", "mg/dL", new DemographicContext(35, null))).isEmpty();
        assertThat(parser.parse("Male: 0.7-1.3", "mg/dL", new DemographicContext(35, BiologicalSex.MALE))).isEmpty();
    }

    @Test
    void acceptsOnlySafeTrailingParentheticalReferenceAnnotations() {
        ReferenceRange egfr = parser.parse(">= 90 (Normal)", "mL/min/1.73m2").orElseThrow();
        assertThat(egfr.minimum()).isEqualByComparingTo("90");
        assertThat(egfr.maximum()).isNull();
        assertThat(egfr.rule()).isEqualTo(ReferenceRule.GTE);
        assertThat(egfr.source()).isEqualTo(ReferenceSource.REPORT);
        assertThat(egfr.rawRange()).isEqualTo(">= 90 (Normal)");

        assertThat(parser.parse(">= 90 (<120)", "mL/min/1.73m2")).isEmpty();
        assertThat(parser.parse(">= 90 (stage 1)", "mL/min/1.73m2")).isEmpty();
    }

    private void assertRule(String raw, ReferenceRule rule) {
        assertThat(parser.parse(raw, "mg/dL").orElseThrow().rule()).isEqualTo(rule);
    }
}
