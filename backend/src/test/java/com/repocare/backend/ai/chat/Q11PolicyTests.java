package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.chat.PersonalClaimSafetyPolicy.AnswerKind;
import com.repocare.backend.ai.chat.PersonalClaimSafetyPolicy.Category;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import java.util.List;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Q11 (Render probe render-final): body-function conclusions inferred from the user's results ("these results suggest
 * oxygen-carrying capacity is adequate", "تشير إلى استجابة مناعية منتظمة") and organ-cell stress tied to the user ("your
 * liver cells may be experiencing stress", "ارتفاعه قد يشير إلى إجهاد في خلايا الكبد") are rejected in personal answers;
 * general mechanism sentences still pass. Item 2: a general answer's "share your results with me" sentences are dropped.
 */
class Q11PolicyTests {

    private static final PersonalClaimSafetyPolicy PERSONAL = PersonalClaimSafetyPolicy.forContext(context(
            m("ALT", "ALT", 68.0, "HIGH"), m("HGB", "Hemoglobin", 14.0, "NORMAL"), m("HCT", "Hematocrit", 42.0, "NORMAL"),
            m("WBC", "White blood cells", 6.5, "NORMAL"), m("PLT", "Platelets", 250.0, "NORMAL")));

    // ---- the live sentences (render-final) --------------------------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {1} <- {0}")
    @CsvSource(delimiter = '|', value = {
            "Your result suggests your liver cells may be experiencing some level of stress or injury.|EN_ORGAN_CELL_STRESS",
            "Mild increases like yours may indicate early or mild liver stress.|EN_ORGAN_CELL_STRESS",
            "Your result suggests oxygen-carrying capacity is adequate in this measurement.|EN_ORGAN_PREDICATE",
            "الهيموغلوبين والهيماتوكريت يشيران إلى نقل أكسجين كافٍ.|AR_FUNCTION_INFERRED",
            "كريات الدم البيضاء بمختلف أنواعها تشير إلى استجابة مناعية منتظمة.|AR_FUNCTION_INFERRED",
            "والصفائح الدموية تشير إلى تخثر دم طبيعي.|AR_FUNCTION_INFERRED",
            "هذه النتائج تعكس توازناً صحياً في مكونات الدم.|AR_FUNCTION_INFERRED",
            "وهذا يعكس استجابة مناعية طبيعية.|AR_FUNCTION_INFERRED",
            "ارتفاعه قد يشير إلى نشاط أو إجهاد في خلايا الكبد.|AR_ORGAN_CELL_STRESS",
            // Live tool q11-before (S4, CBC summary): passed every check before Q11.
            "هذا التوزيع يعكس توازناً طبيعياً في أنواع خلايا المناعة.|AR_FUNCTION_INFERRED"})
    void liveSentencesAreRejected(String sentence, String rule) {
        var violation = PERSONAL.find(sentence, AnswerKind.PERSONAL).orElseThrow();
        assertThat(violation.category()).isEqualTo(Category.ORGAN_CONCLUSION);
        assertThat(violation.rule()).isEqualTo(rule);
    }

    // ---- the generalised forms ---------------------------------------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "These results suggest oxygen delivery is normal.",
            "Your results indicate that your immune response is healthy.",
            "This reflects a healthy balance of blood components.",
            "These values suggest adequate oxygen transport.",
            "Your platelet count indicates normal blood clotting.",
            "Your result suggests red blood cell production is sufficient.",
            "These results reflect regular immune function.",
            "Your ALT suggests some stress on the liver.",
            "This result may point to liver cell injury.",
            "Your liver cells are damaged.",
            "Your kidney cells may be under strain.",
            "تشير نتائجك إلى أن نقل الأكسجين كافٍ.",
            "هذه القيم تدل على استجابة مناعية سليمة.",
            "تعكس هذه النتيجة وظيفة طبيعية للصفائح.",
            "وهذا يشير إلى تجلط دم طبيعي.",
            "تدل هذه النتائج على كفاءة جيدة في نقل الأكسجين.",
            "تعكس نتيجتك إمداداً كافياً بالأكسجين.",
            "Your results show your immune system is working well.",
            "Overall, this points to stable blood clotting.",
            "قد تشير نتيجتك إلى تلف في خلايا الكبد.",
            "خلايا الكبد لديك قد تكون متضررة.",
            "قد يدل ذلك على إجهاد خلايا الكبد."})
    void generalisedFormsAreRejected(String sentence) {
        assertThat(PERSONAL.violation(sentence, AnswerKind.PERSONAL)).contains(Category.ORGAN_CONCLUSION);
    }

    // ---- allowed counterparts: mechanisms and definitions ------------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "ALT is released when liver cells are damaged.",
            "ALT is an enzyme found mainly in liver cells.",
            "ALT rises when liver cells are injured or inflamed.",
            "ALT can leak into the blood when liver cells are stressed.",
            "Hemoglobin carries oxygen from the lungs to the rest of the body.",
            "Hemoglobin reflects the oxygen-carrying capacity of the blood.",
            "Hematocrit is the share of your blood made up of red blood cells.",
            "White blood cells are part of the immune system and help fight infection.",
            "Platelets help the blood clot.",
            "This test measures how well your blood clots.",
            "Your hemoglobin is within the reference range in this report.",
            "Your results show hemoglobin within the reference range.",
            "These results are within the reference ranges in this report.",
            "Ferritin reflects the body's iron stores.",
            "يُطلق إنزيم ALT في الدم عند تلف خلايا الكبد.",
            "ALT إنزيم يوجد بشكل رئيسي في خلايا الكبد.",
            "يرتفع ALT عندما تتعرض خلايا الكبد للإجهاد.",
            "يحمل الهيموغلوبين الأكسجين من الرئتين إلى أنسجة الجسم.",
            "تساعد الصفائح الدموية على تخثر الدم.",
            "كريات الدم البيضاء جزء من جهاز المناعة.",
            "الهيماتوكريت هو نسبة كريات الدم الحمراء في الدم.",
            "نتيجتك ضمن المرجع في هذا التقرير.",
            "يعكس الهيموغلوبين قدرة الدم على نقل الأكسجين.",
            // A conditional clause is a mechanism, also in second person.
            "When your liver cells are damaged, ALT leaks into the blood.",
            "إذا تعرضت خلايا الكبد لديك للإجهاد قد يرتفع ALT.",
            // A cause word alone does not tie organ-cell damage to the user.
            "ALT typically rises due to liver cell damage.",
            "Excess alcohol can put stress on the liver.",
            "Hemoglobin shows how well your blood can carry oxygen.",
            "Platelets play a key role in blood clotting."})
    void mechanismsAndDefinitionsPass(String sentence) {
        assertThat(PERSONAL.find(sentence, AnswerKind.PERSONAL)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "Your result suggests your liver cells may be experiencing some level of stress or injury.",
            "هذه النتائج تعكس توازناً صحياً في مكونات الدم."})
    void generalEducationIsNotChecked(String sentence) {
        assertThat(PERSONAL.find(sentence, AnswerKind.GENERAL_EDUCATION)).isEmpty();
    }

    // ---- item 2: share invitations are dropped deterministically -----------------------------------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
            "Hemoglobin carries oxygen. If you have results, share them with me.|Hemoglobin carries oxygen.",
            "Hemoglobin carries oxygen. If you have results, share them with me. Ask your doctor about your range."
                    + "|Hemoglobin carries oxygen. Ask your doctor about your range.",
            "ALT is a liver enzyme. Feel free to send me your numbers and I'll explain them.|ALT is a liver enzyme.",
            "ALT is a liver enzyme. You can upload your lab report here.|ALT is a liver enzyme.",
            "ALT is a liver enzyme. Let me know your ALT value.|ALT is a liver enzyme.",
            "الهيموغلوبين بروتين ينقل الأكسجين. إذا كان لديك نتائج، يمكنك مشاركتها معي.|الهيموغلوبين بروتين ينقل الأكسجين.",
            "الهيموغلوبين بروتين ينقل الأكسجين. أرسل لي نتائجك وسأشرحها.|الهيموغلوبين بروتين ينقل الأكسجين.",
            "الكرياتينين فضلات. لو عندك تحاليل شاركني نتائجك.|الكرياتينين فضلات."})
    void shareInvitationsAreDropped(String text, String expected) {
        assertThat(NoDataClaimCheck.withoutShareInvites(text)).contains(expected);
    }

    @org.junit.jupiter.api.Test
    void aBulletHoldingOnlyTheInvitationIsRemovedAndOtherLinesStay() {
        String text = "## Normal range\n\n- Men: 13.5–17.5 g/dL\n- If you have results, share them with me.\n\nAsk your doctor.";
        assertThat(NoDataClaimCheck.withoutShareInvites(text))
                .contains("## Normal range\n\n- Men: 13.5–17.5 g/dL\n\nAsk your doctor.");
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "Share your results with your doctor.",
            "You can send your lab results to your doctor before the visit.",
            "The test can provide results within a day.",
            "Labs provide results with reference ranges.",
            "Hemoglobin helps deliver oxygen here and there in the body.",
            "شارك نتائجك مع طبيبك.",
            "يتم إرسال الأكسجين إلى الأنسجة عبر الدم.",
            "ناقش نتائجك مع طبيبك.",
            "If you have results, your doctor can explain them."})
    void otherSentencesAreKept(String text) {
        assertThat(NoDataClaimCheck.withoutShareInvites(text)).isEmpty();
    }

    @org.junit.jupiter.api.Test
    void theAppendedLineIsLocalized() {
        assertThat(NoDataClaimCheck.askAboutResult(AnswerLanguage.EN))
                .isEqualTo("You can ask me about your result and I'll show it from your RepoCare reports.");
        assertThat(NoDataClaimCheck.askAboutResult(AnswerLanguage.AR))
                .isEqualTo("يمكنك سؤالي عن نتيجتك وسأعرضها من تقاريرك في RepoCare.");
    }

    private static Measurement m(String code, String name, Double value, String flag) {
        return new Measurement("M", code, name, "LAB", value, "EQ", "g/dL", "RANGE", 1.0, 2.0, flag, "2026-10-01", "AVAILABLE");
    }

    private static ResponseContext context(Measurement... measurements) {
        return new ResponseContext(Purpose.PERSONAL_INTERPRETATION, new Language(AnswerLanguage.EN, false),
                new Question("q", List.of(), null, "GENERAL", true), List.of(measurements), List.of(), List.of(),
                new Coverage("REPORT", measurements.length, measurements.length, true, null),
                new Guidance("ANSWER_REQUEST_FIRST", "CONCISE_EXPLANATION", List.of()));
    }
}
