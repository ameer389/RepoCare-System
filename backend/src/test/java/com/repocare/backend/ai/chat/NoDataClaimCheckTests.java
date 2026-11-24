package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Q9: generated text that says the user has no data, or asks them to share a report, is detected (EN, MSA, dialect). */
class NoDataClaimCheckTests {

    @ParameterizedTest(name = "[{index}] {1} <- {0}")
    @CsvSource(delimiter = '|', value = {
            // Live sentences (R1, R2, H5, A3, K1, O3).
            "لا تتوفر لديّ نتائج اختبارات حالية في هذا الطلب لتقييم درجة صحة قلبك بشكل شخصي.|AR_NO_DATA_CLAIM",
            "لا توجد نتائج قياس ضربات القلب في السياق الحالي، لذلك لا يمكنني تقييم نبضك.|AR_NO_DATA_CLAIM",
            "إذا كنت تريد معرفة نتيجة هيموغلوبينك الخاصة، يمكنك مشاركة تقرير المختبر لديك لكي نناقشها معًا.|AR_SHARE_REPORT_ASK",
            "You don't have CBC results in the latest report; please share that report.|EN_NO_DATA_CLAIM",
            "Please share that report so I can explain it.|EN_SHARE_REPORT_ASK",
            "ليس لديك نتائج لوظائف الكبد.|AR_NO_DATA_CLAIM",
            "لا تتوفر لديك نتائج تحاليل حتى الآن.|AR_NO_DATA_CLAIM",
            "ما عندك تحاليل مسجلة.|AR_NO_DATA_CLAIM",
            "أرسل تقريرك وسأشرحه لك.|AR_SHARE_REPORT_ASK",
            "شارك تقريرك الطبي معي.|AR_SHARE_REPORT_ASK",
            "ارفع نتائج تحاليلك في التطبيق.|AR_SHARE_REPORT_ASK",
            "I don't see any lab results for you.|EN_NO_DATA_CLAIM",
            "There are no heart rate results in the current context.|EN_NO_DATA_CLAIM",
            "You haven't uploaded any reports yet.|EN_NO_DATA_CLAIM",
            "If you upload your report, I can explain it.|EN_SHARE_REPORT_ASK"})
    void noDataClaimsAreDetected(String text, String rule) {
        assertThat(NoDataClaimCheck.rule(text)).contains(rule);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "Sodium is not available in this report.",
            "There is no eGFR result in this report.",
            "No eGFR result is available in this report.",
            "لا تتوفر نتيجة الصوديوم في هذا التقرير.",
            "لا تتوفر نتائج eGFR في هذا التقرير.",
            "eGFR غير متوفرة في هذا التقرير.",
            "Share these results with your doctor.",
            "Please share your report with your doctor at your next visit.",
            "شارك نتائجك مع طبيبك.",
            "ناقش نتائجك مع طبيبك.",
            "Your sodium is below the reference range in this report.",
            "There are no previous results to compare with.",
            "لا توجد نتائج سابقة للمقارنة.",
            "لا تتوفر نتيجة الهيموغلوبين في التقرير المرفق.",
            "Hemoglobin is a protein in red blood cells."})
    void ordinaryStatementsPass(String text) {
        assertThat(NoDataClaimCheck.rule(text)).isEmpty();
    }
}
