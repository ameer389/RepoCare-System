package com.repocare.backend.insight;

import static com.repocare.backend.insight.InsightLanguage.ARABIC;
import static com.repocare.backend.insight.InsightLanguage.ENGLISH;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.insight.ReportInsightSummaryWriter.AbnormalResult;
import com.repocare.backend.insight.ReportInsightSummaryWriter.Counts;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Expected strings follow shared/domain/report-insights.md (Summary Wording), including its examples. */
class ReportInsightSummaryWriterTests {

    private static final List<AbnormalResult> THREE_ABNORMAL = List.of(
            new AbnormalResult("Hemoglobin", false),
            new AbnormalResult("White Blood Cell Count", true),
            new AbnormalResult("Platelet Count", true));

    @Test
    void someAbnormal() {
        Counts counts = new Counts(18, 15, 0, THREE_ABNORMAL);

        assertThat(ReportInsightSummaryWriter.summary(ENGLISH, counts)).isEqualTo(
                "This report has 18 results. 3 are outside their reference ranges: Hemoglobin (low), "
                        + "White Blood Cell Count (high), Platelet Count (high).");
        assertThat(ReportInsightSummaryWriter.summary(ARABIC, counts)).isEqualTo(
                "في هذا التقرير 18 نتيجة، منها 3 نتائج خارج النطاق المرجعي: Hemoglobin (منخفض)، "
                        + "White Blood Cell Count (مرتفع)، Platelet Count (مرتفع).");
    }

    @Test
    void oneAbnormalUsesSingularForms() {
        Counts counts = new Counts(5, 4, 0, List.of(new AbnormalResult("Potassium", true)));

        assertThat(ReportInsightSummaryWriter.summary(ENGLISH, counts)).isEqualTo(
                "This report has 5 results. 1 is outside its reference range: Potassium (high).");
        assertThat(ReportInsightSummaryWriter.summary(ARABIC, counts)).isEqualTo(
                "في هذا التقرير 5 نتائج، منها نتيجة واحدة خارج النطاق المرجعي: Potassium (مرتفع).");
    }

    @Test
    void someAbnormalWithResultsThatCouldNotBeCompared() {
        Counts counts = new Counts(4, 1, 2, List.of(new AbnormalResult("ALT", true)));

        assertThat(ReportInsightSummaryWriter.summary(ENGLISH, counts)).isEqualTo(
                "This report has 4 results. 1 is outside its reference range: ALT (high). "
                        + "2 results could not be compared with a reference range.");
        assertThat(ReportInsightSummaryWriter.summary(ARABIC, counts)).isEqualTo(
                "في هذا التقرير 4 نتائج، منها نتيجة واحدة خارج النطاق المرجعي: ALT (مرتفع). "
                        + "نتيجتان دون مقارنة بنطاق مرجعي.");
    }

    @Test
    void allNormal() {
        Counts counts = new Counts(18, 18, 0, List.of());

        assertThat(ReportInsightSummaryWriter.summary(ENGLISH, counts))
                .isEqualTo("This report has 18 results, and all of them are within their reference ranges.");
        assertThat(ReportInsightSummaryWriter.summary(ARABIC, counts))
                .isEqualTo("في هذا التقرير 18 نتيجة، وجميعها ضمن النطاق المرجعي.");
    }

    @Test
    void oneNormalResult() {
        Counts counts = new Counts(1, 1, 0, List.of());

        assertThat(ReportInsightSummaryWriter.summary(ENGLISH, counts))
                .isEqualTo("This report has 1 result, and it is within its reference range.");
        assertThat(ReportInsightSummaryWriter.summary(ARABIC, counts))
                .isEqualTo("في هذا التقرير نتيجة واحدة، وهي ضمن النطاق المرجعي.");
    }

    @Test
    void noneAbnormalWithResultsThatCouldNotBeCompared() {
        Counts counts = new Counts(18, 16, 2, List.of());

        assertThat(ReportInsightSummaryWriter.summary(ENGLISH, counts)).isEqualTo(
                "This report has 18 results. 16 are within their reference ranges. "
                        + "2 results could not be compared with a reference range.");
        assertThat(ReportInsightSummaryWriter.summary(ARABIC, counts)).isEqualTo(
                "في هذا التقرير 18 نتيجة، منها 16 نتيجة ضمن النطاق المرجعي. نتيجتان دون مقارنة بنطاق مرجعي.");
    }

    @Test
    void oneNormalAndOneThatCouldNotBeCompared() {
        Counts counts = new Counts(2, 1, 1, List.of());

        assertThat(ReportInsightSummaryWriter.summary(ENGLISH, counts)).isEqualTo(
                "This report has 2 results. 1 is within its reference range. "
                        + "1 result could not be compared with a reference range.");
        assertThat(ReportInsightSummaryWriter.summary(ARABIC, counts)).isEqualTo(
                "في هذا التقرير نتيجتان، منها نتيجة واحدة ضمن النطاق المرجعي. نتيجة واحدة دون مقارنة بنطاق مرجعي.");
    }

    @Test
    void noAbnormalAndNoNormalResults() {
        Counts counts = new Counts(3, 0, 3, List.of());

        assertThat(ReportInsightSummaryWriter.summary(ENGLISH, counts)).isEqualTo(
                "This report has 3 results. 3 results could not be compared with a reference range.");
        assertThat(ReportInsightSummaryWriter.summary(ARABIC, counts)).isEqualTo(
                "في هذا التقرير 3 نتائج. 3 نتائج دون مقارنة بنطاق مرجعي.");
    }

    @Test
    void requiresAtLeastOneMeasuredResult() {
        assertThatThrownBy(() -> ReportInsightSummaryWriter.summary(ENGLISH, new Counts(0, 0, 0, List.of())))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
