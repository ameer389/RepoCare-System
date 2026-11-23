package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;
import com.repocare.backend.ai.context.MedicalReportBiomarkerContext;
import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.math.BigDecimal;
import java.util.List;

/** Cross-service assertions for authoritative result rows; exact layout lives in formatter tests. */
public final class PersonalResultAssertions {
    private PersonalResultAssertions() { }

    public static void assertAvailableRows(String answer, List<MedicalReportBiomarkerContext> rows, boolean arabic) {
        for (var row : rows) {
            if (row.value() == null) continue;
            String name = ChatBiomarkerDisplayNames.name(row.code(), arabic ? AnswerLanguage.AR : AnswerLanguage.EN);
            var matching = answer.lines().filter(line -> line.startsWith("- ")
                    && (line.startsWith("- " + name + ":") || line.startsWith("- **" + name + ":**"))).toList();
            assertThat(matching).as(row.code()).hasSize(1);
            if (row.valueComparator() == null) continue;
            String comparator = switch (row.valueComparator()) {
                case "LT" -> "< "; case "LTE" -> "≤ "; case "GT" -> "> "; case "GTE" -> "≥ "; default -> "";
            };
            String value = comparator + BigDecimal.valueOf(row.value()).stripTrailingZeros().toPlainString()
                    + (row.unit() == null || row.unit().isBlank() ? "" : " " + row.unit());
            assertThat(matching.get(0)).contains(arabic ? "\u2066" + value + "\u2069" : value);
            if ("HIGH".equals(row.flag())) assertThat(matching.get(0)).contains(arabic ? "مرتفع ↑" : "High ↑");
            if ("LOW".equals(row.flag())) assertThat(matching.get(0)).contains(arabic ? "منخفض ↓" : "Low ↓");
        }
    }
}
