package com.repocare.backend.report.structured;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.firebase.document.ValueComparator;
import org.junit.jupiter.api.Test;

class RawNumericValueParserTests {

    private final RawNumericValueParser parser = new RawNumericValueParser();

    @Test
    void parsesExactAndBoundedPatientValuesWithoutFlatteningComparators() {
        assertParsed("14.2", null, "14.2", ValueComparator.EQ);
        assertParsed(">60", null, "60", ValueComparator.GT);
        assertParsed(">=90", null, "90", ValueComparator.GTE);
        assertParsed("<5", null, "5", ValueComparator.LT);
        assertParsed("<=1.2", null, "1.2", ValueComparator.LTE);
    }

    @Test
    void usesComparatorEvidenceWhenTextHasNoComparator() {
        assertParsed("60", ValueComparator.GT, "60", ValueComparator.GT);
        assertParsed("90", ValueComparator.GTE, "90", ValueComparator.GTE);
        assertParsed("5", ValueComparator.LT, "5", ValueComparator.LT);
        assertParsed("1.2", ValueComparator.LTE, "1.2", ValueComparator.LTE);
        assertParsed(">60", ValueComparator.GT, "60", ValueComparator.GT);
        assertParsed("14.2", null, "14.2", ValueComparator.EQ);

        assertThat(parser.parse(">60", ValueComparator.LT)).isEmpty();
        assertThat(parser.parse(">=90", ValueComparator.GT)).isEmpty();
    }

    @Test
    void supportsOnlySafeThousandsSeparatorsAndRejectsAmbiguousOrMalformedValues() {
        assertParsed("5,100", ValueComparator.EQ, "5100", ValueComparator.EQ);

        assertThat(parser.parse("5,10", ValueComparator.EQ)).isEmpty();
        assertThat(parser.parse("1,2", ValueComparator.EQ)).isEmpty();
        assertThat(parser.parse("14..2", ValueComparator.EQ)).isEmpty();
        assertThat(parser.parse("positive", ValueComparator.EQ)).isEmpty();
    }

    @Test
    void rejectsNegativeValuesForEveryComparatorButKeepsZero() {
        assertThat(parser.parse("-13.5", null)).isEmpty();
        assertThat(parser.parse("-13.5", ValueComparator.EQ)).isEmpty();
        assertThat(parser.parse("-1", ValueComparator.GT)).isEmpty();
        assertThat(parser.parse("<-5", null)).isEmpty();
        assertThat(parser.parse(">= -0.5", null)).isEmpty();
        assertThat(parser.parse("-5,100", null)).isEmpty();

        assertParsed("0", null, "0", ValueComparator.EQ);
        assertParsed("0.0", null, "0", ValueComparator.EQ);
        assertParsed("-0", null, "0", ValueComparator.EQ);
        assertParsed("+4.2", null, "4.2", ValueComparator.EQ);
    }

    private void assertParsed(String raw, ValueComparator evidence, String value, ValueComparator comparator) {
        ParsedNumericValue parsed = parser.parse(raw, evidence).orElseThrow();
        assertThat(parsed.value()).isEqualByComparingTo(value);
        assertThat(parsed.comparator()).isEqualTo(comparator);
    }
}
