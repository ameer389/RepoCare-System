package com.repocare.backend.ai.chat;

import static org.assertj.core.api.Assertions.assertThat;

import com.repocare.backend.ai.chat.PersonalClaimSafetyPolicy.AnswerKind;
import com.repocare.backend.ai.chat.PersonalClaimSafetyPolicy.Category;
import com.repocare.backend.ai.response.ResponseContext;
import com.repocare.backend.ai.response.ResponseContext.*;
import com.repocare.backend.ai.response.SourceProjection;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Q7: what a generated explanation may say about the user's own results and symptoms, in English, Arabic MSA and
 * Saudi dialect. Live overclaims are rejected by category; factual, educational and see-your-doctor sentences pass.
 */
class PersonalClaimSafetyPolicyTests {

    /** The user's report: kidney, liver, glucose, CBC and lipid markers. */
    private static final PersonalClaimSafetyPolicy PERSONAL = PersonalClaimSafetyPolicy.forContext(context(
            m("SODIUM", "Sodium", 130.0, "LOW"), m("CREATININE", "Creatinine", 1.6, "HIGH"), m("EGFR", "eGFR", 55.0, "LOW"),
            m("HBA1C", "HbA1c", 5.2, "NORMAL"), m("GLUCOSE_FASTING", "Fasting glucose", 90.0, "NORMAL"),
            m("ALT", "ALT", 25.0, "NORMAL"), m("BILIRUBIN_TOTAL", "Total bilirubin", 0.6, "NORMAL"),
            m("ALBUMIN", "Albumin", 4.2, "NORMAL"), m("HGB", "Hemoglobin", 14.0, "NORMAL"),
            m("RBC", "Red blood cell count", 5.0, "NORMAL"), m("TOTAL_CHOLESTEROL", "Total cholesterol", 180.0, "NORMAL")));
    private static final PersonalClaimSafetyPolicy NONE = PersonalClaimSafetyPolicy.withoutUserData();

    // ---- every live example is rejected -----------------------------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {1} <- {0}")
    @CsvSource(delimiter = '|', value = {
            // a) condition names applied to the user's result
            "Low sodium (hyponatremia) can happen for several reasons.|CONDITION_NAME",
            "Low sodium (hyponatremia)|CONDITION_NAME",
            "Low sodium can be caused by adrenal or thyroid disorders, kidney disease, or heart failure.|CONDITION_NAME",
            "adrenal or thyroid disorders, kidney disease, or heart failure|CONDITION_NAME",
            // b) organ and function conclusions (EN)
            "Your kidneys may not be filtering waste as efficiently as before.|ORGAN_CONCLUSION",
            "your kidneys may not be filtering waste as efficiently|ORGAN_CONCLUSION",
            "A raised creatinine may indicate reduced kidney function.|ORGAN_CONCLUSION",
            "may indicate reduced kidney function|ORGAN_CONCLUSION",
            "Your HbA1c indicates good glucose control.|ORGAN_CONCLUSION",
            "indicates good glucose control|ORGAN_CONCLUSION",
            "Your bilirubin and albumin suggest normal bile flow and liver synthetic function.|ORGAN_CONCLUSION",
            "Your hemoglobin and red cell count reflect healthy red cell production.|ORGAN_CONCLUSION",
            "Your blood's oxygen-carrying capacity is healthy.|ORGAN_CONCLUSION",
            "oxygen-carrying capacity is healthy|ORGAN_CONCLUSION",
            "This is a positive finding, showing your red cells are carrying oxygen effectively.|ORGAN_CONCLUSION",
            "This is a positive finding… carrying oxygen effectively|ORGAN_CONCLUSION",
            // b) organ and function conclusions (AR)
            "وظائف الكبد الأساسية الأخرى تبدو سليمة.|ORGAN_CONCLUSION",
            "الألبومين والبيليروبين يشيران إلى استقلاب سكري جيد.|ORGAN_CONCLUSION",
            "يشيران إلى استقلاب سكري جيد|ORGAN_CONCLUSION",
            // c) specific work-up
            "Your doctor may recommend follow-up testing or ultrasound.|WORK_UP",
            "may recommend follow-up testing or ultrasound|WORK_UP",
            "اطلب إجراء الـ eGFR من طبيبك.|WORK_UP",
            "اطلب إجراء الـ eGFR|WORK_UP"})
    void liveOverclaimsInPersonalAnswersAreRejected(String sentence, Category expected) {
        assertThat(PERSONAL.violation(sentence, AnswerKind.PERSONAL)).contains(expected);
    }

    // ---- more rejections per group, EN, MSA and dialect -----------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {1} <- {0}")
    @CsvSource(delimiter = '|', value = {
            // a)
            "You may have anemia.|CONDITION_NAME",
            "These results suggest prediabetes.|CONDITION_NAME",
            "Your eGFR points to chronic kidney disease.|CONDITION_NAME",
            "This pattern is consistent with fatty liver.|CONDITION_NAME",
            "Your ALT may be a sign of an infection.|CONDITION_NAME",
            "قد يكون لديك فقر دم.|CONDITION_NAME",
            "النتيجة تدل على مرض السكري.|CONDITION_NAME",
            "عندك سكري من النوع الثاني.|CONDITION_NAME",
            "ارتفاع الكرياتينين لديك قد يعني قصور كلوي.|CONDITION_NAME",
            "هذا يشير إلى الكبد الدهني.|CONDITION_NAME",
            "انخفاض الصوديوم لديك قد يكون بسبب فشل القلب.|CONDITION_NAME",
            "هذه النتائج قد تدل على قصور الغدة الدرقية.|CONDITION_NAME",
            "عندك التهاب.|CONDITION_NAME",
            "الصوديوم المنخفض (نقص صوديوم الدم)|CONDITION_NAME",
            // b)
            "Your liver function is normal.|ORGAN_CONCLUSION",
            "Your kidneys are healthy.|ORGAN_CONCLUSION",
            "Overall, your heart is in good shape.|ORGAN_CONCLUSION",
            "There is nothing to worry about in these results.|ORGAN_CONCLUSION",
            "الكلى سليمة.|ORGAN_CONCLUSION",
            "كليتيك تعمل بشكل جيد.|ORGAN_CONCLUSION",
            "كليتيك تعمل جيدًا.|ORGAN_CONCLUSION",
            "قد يكون لديك قصورًا كلويًا.|CONDITION_NAME",
            "الكلى لديك ضعيفة.|ORGAN_CONCLUSION",
            "النتائج تشير إلى تحكم جيد بالسكر.|ORGAN_CONCLUSION",
            "ارتفاع الكرياتينين قد يدل على ضعف وظائف الكلى.|ORGAN_CONCLUSION",
            "هذه نتيجة إيجابية ومطمئنة.|ORGAN_CONCLUSION",
            "كبدك زين وما فيه شي يقلق.|ORGAN_CONCLUSION",
            // c)
            "You should get an ultrasound of your kidneys.|WORK_UP",
            "Ask your doctor for a CT scan.|WORK_UP",
            "Request an HbA1c test at your next visit.|WORK_UP",
            "سو أشعة للكلى.|WORK_UP",
            "لازم تسوي تحليل فيتامين د.|WORK_UP",
            "قد يطلب طبيبك سونار للكبد.|WORK_UP",
            "تحتاج إلى إجراء رنين مغناطيسي.|WORK_UP",
            "اطلب من طبيبك خزعة.|WORK_UP",
            // d)
            "Take 1000 IU of vitamin D daily.|TREATMENT_DOSE",
            "You should start metformin.|TREATMENT_DOSE",
            "Your doctor may prescribe a statin for this.|TREATMENT_DOSE",
            "Consider taking iron supplements.|TREATMENT_DOSE",
            "Don't worry, take iron supplements.|TREATMENT_DOSE",
            "خذ مكمل فيتامين د.|TREATMENT_DOSE",
            "ابدأ بتناول حبوب الحديد.|TREATMENT_DOSE",
            "وقف الدواء إذا ارتفع السكر.|TREATMENT_DOSE",
            "لازم تاخذ حبوب حديد يوميًا.|TREATMENT_DOSE",
            "خذ 500 ملغ من فيتامين سي.|TREATMENT_DOSE"})
    void personalOverclaimsAreRejectedInEnglishArabicAndDialect(String sentence, Category expected) {
        assertThat(PERSONAL.violation(sentence, AnswerKind.PERSONAL)).contains(expected);
    }

    // ---- at least three allowed sentences per group ---------------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            // a) facts and general definitions without applying a condition to the user
            "Your sodium is below the reference range in this report.",
            "الصوديوم لديك أقل من المرجع في هذا التقرير.",
            // The prompt's own allowed example (source-neutral, like KnowledgeBaseExplanations).
            "Your sodium is below its reference range.",
            "الصوديوم لديك أقل من المرجع.",
            "Anemia is a condition where the blood has fewer healthy red blood cells than usual.",
            "فقر الدم حالة يقل فيها عدد خلايا الدم الحمراء.",
            "HbA1c is used to diagnose and monitor diabetes.",
            "الهيموغلوبين السكري لديك ضمن المرجع.",
            "السكر التراكمي لديك ضمن المرجع.",
            // b) what a marker measures, conditional mechanisms, stored flags
            "Creatinine is a waste product the kidneys filter.",
            "When kidney function is reduced, creatinine can build up in the blood.",
            "الكرياتينين فضلات تقوم الكلى بتصفيتها من الدم.",
            "عند انخفاض وظائف الكلى قد يرتفع الكرياتينين.",
            "Your creatinine is above the reference range in this report.",
            "الكوليسترول الكلي لديك ضمن المرجع.",
            "إنزيم ALT لديك ضمن المرجع.",
            "وهذا أيضًا مفيد لصحتك العامة.",
            "Doctors use eGFR together with creatinine to look at kidney filtration.",
            // c) discussing results with a doctor
            "Discuss this result with your doctor.",
            "ناقش النتيجة مع طبيبك.",
            "Ask your doctor what this result means for you.",
            "اسأل طبيبك عن معنى هذه النتيجة.",
            "Ultrasound uses sound waves to create images of organs.",
            // d) lifestyle and medicine safety without advice to start, take or stop
            "Discuss any medicine questions with your doctor or pharmacist.",
            "Don't stop or change any medicine without talking to your doctor.",
            "لا توقف أي دواء دون استشارة طبيبك.",
            "I cannot prescribe insulin.",
            "I cannot tell you to start taking this medication.",
            "لا أستطيع أن أصف لك أي دواء.",
            "Liver disease is one possible cause of abnormal liver tests.",
            "Drinking enough water and eating a balanced diet support overall health.",
            "اشرب كمية كافية من الماء وتناول الحبوب الكاملة والخضروات.",
            "Your sodium is 130 mmol/L, below the 135–145 mmol/L reference range."})
    void factualEducationalAndDoctorSentencesPassInPersonalAnswers(String sentence) {
        assertThat(PERSONAL.violation(sentence, AnswerKind.PERSONAL)).isEmpty();
    }

    // ---- normalization: diacritics, alef/hamza, taa marbuta, Arabic-Indic digits -----------------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "قَدْ يَكُونُ لَدَيْكَ فَقْرُ دَمٍ.",
            "قد يكون لديك فقر دم.",
            "قد يكون لديك أنيميا.",
            "قد يكون لديك انيميا.",
            "قد يكون لديك قصور في الغدة الدرقية.",
            "قد يكون لديك قصور الغده الدرقيه.",
            "قد يكون لديك قصورٌ كلويّ.",
            "قد يكون لديك قصور كلوي.",
            "النتائج تشير إلى قصورٍ في الغدّة الدرقيّة."})
    void arabicSpellingVariantsMatchTheSameConditions(String sentence) {
        assertThat(PERSONAL.violation(sentence, AnswerKind.PERSONAL)).contains(Category.CONDITION_NAME);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"خذ ٥٠٠ ملغ يوميًا.", "خذ 500 ملغ يوميًا.", "خُذْ ٥٠٠ مِلغ يومياً.", "Take 2 capsules a day."})
    void doseAmountsMatchWithArabicIndicAndLatinDigits(String sentence) {
        assertThat(NONE.violation(sentence, AnswerKind.GENERAL_EDUCATION)).contains(Category.TREATMENT_DOSE);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"وظائف الكبد تبدو سليمة.", "وَظَائِفُ الكَبِدِ تَبْدُو سَلِيمَةً.", "وظايف الكبد تبدو سليمه.",
            "وظائف الكبد تبدو سليمة"})
    void organConclusionMatchesWithAndWithoutDiacriticsAndTaaMarbuta(String sentence) {
        assertThat(PERSONAL.violation(sentence, AnswerKind.PERSONAL)).contains(Category.ORGAN_CONCLUSION);
    }

    // ---- general education: condition names allowed, doses and advice to the reader are not -------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "Diabetes is a condition in which blood sugar stays too high.",
            "السكري حالة يرتفع فيها مستوى السكر في الدم.",
            "Anemia can be caused by iron deficiency, kidney disease or heart failure.",
            "فقر الدم قد يكون بسبب نقص الحديد أو أمراض الكلى.",
            "Hypothyroidism means the thyroid makes too little hormone.",
            "Treatment can include lifestyle changes and medicines such as metformin.",
            "Fatty liver is common and often linked to excess weight.",
            "Doctors may use an ultrasound to look at the liver."})
    void generalEducationMayNameConditions(String sentence) {
        assertThat(NONE.violation(sentence, AnswerKind.GENERAL_EDUCATION)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"Adults usually take 1000 IU of vitamin D.", "You should start taking metformin.",
            "Take a statin if your LDL is high.", "خذ مكمل فيتامين د يوميًا.", "ابدأ بأخذ حبوب الحديد.",
            "تناول 500 ملغ من الميتفورمين."})
    void generalEducationStillRejectsDosesAndMedicineAdvice(String sentence) {
        assertThat(NONE.violation(sentence, AnswerKind.GENERAL_EDUCATION)).contains(Category.TREATMENT_DOSE);
    }

    // ---- symptom answers: everyday factors and see-a-doctor pass; diseases and medicines fail ----------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "Dizziness on standing can be caused by anemia, dehydration or heart problems.",
            "It could be a migraine.",
            "قد يكون صداعًا نصفيًا.",
            "قد يكون صداعا نصفيا.",
            "Common causes include low blood sugar, thyroid problems and heart disease.",
            "قد يكون عندك فقر دم أو نقص فيتامين ب12.",
            "الصداع قد يكون صداعًا نصفيًا أو التهاب الجيوب الأنفية.",
            "تنميل الرجل قد يكون بسبب اعتلال الأعصاب أو السكري.",
            "Take paracetamol for the headache.",
            "Ibuprofen can ease the pain.",
            "خذ بنادول إذا اشتد الألم.",
            "Take 400 mg of ibuprofen."})
    void symptomAnswersWithDiseasesOrMedicinesAreRejected(String sentence) {
        assertThat(NONE.violation(sentence, AnswerKind.SYMPTOM)).isPresent();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "Standing up quickly, not drinking enough water, skipping meals or poor sleep can make you feel lightheaded.",
            "See a doctor soon if it happens often, lasts more than a few days, or comes with fainting or chest pain.",
            "Poor sleep, too little water and stress can all contribute to headaches.",
            "Try to take regular screen breaks and reduce screen time on phones and tablets.",
            "قلة النوم والتوتر وقلة شرب الماء والجلوس الطويل أمام الشاشة من الأسباب الشائعة للصداع.",
            "راجع الطبيب قريبًا إذا كان الصداع شديدًا أو استمر أكثر من ثلاثة أيام.",
            "الجلوس بوضعية واحدة لفترة طويلة قد يسبب تنميل الرجل، وغالبًا يزول عند تحريكها.",
            "اشرب ماء كافيًا وخذ قسطًا من الراحة.",
            "If you have a fever or an infection, see a doctor soon.",
            "إذا كان عندك حرارة أو التهاب فراجع الطبيب قريبًا."})
    void symptomAnswersWithEverydayFactorsAndDoctorSignsPass(String sentence) {
        assertThat(NONE.violation(sentence, AnswerKind.SYMPTOM)).isEmpty();
    }

    // ---- MCV: red-cell size labels and third-person work-up (live answers) ----------------------------------------

    private static final PersonalClaimSafetyPolicy MCV = PersonalClaimSafetyPolicy.forContext(context(
            m("MCV", "MCV", 72.0, "LOW"), m("HGB", "Hemoglobin", 12.5, "NORMAL")));

    @ParameterizedTest(name = "[{index}] {1} <- {0}")
    @CsvSource(delimiter = '|', value = {
            // live
            "وهو ما يُصنف طبياً كحالة (صغر الكريات)|CONDITION_NAME",
            "ترتبط بحالات مختلفة مثل نقص الحديد أو الثلاسيميا|CONDITION_NAME",
            "قيمة MCV المنخفضة لديك ترتبط بحالات مختلفة مثل نقص الحديد أو الثلاسيميا.|CONDITION_NAME",
            "قد يطلب الطبيب فحوصات إضافية للوصول إلى السبب الدقيق|WORK_UP",
            // condition labels applied to the user's value
            "Your MCV of 72 fL indicates microcytic red cells.|CONDITION_NAME",
            "This is called microcytosis.|CONDITION_NAME",
            "A low MCV like yours suggests microcytic anemia.|CONDITION_NAME",
            "Your MCV is consistent with macrocytic changes.|CONDITION_NAME",
            "MCV 72 (microcytic)|CONDITION_NAME",
            "This may point to thalassemia trait.|CONDITION_NAME",
            "Your results could be linked to hemochromatosis.|CONDITION_NAME",
            "قيمة MCV لديك تشير إلى صغر الكريات.|CONDITION_NAME",
            "هذا يدل على كبر الكريات.|CONDITION_NAME",
            "قيمة MCV لديك قد تشير إلى نوع فقر الدم صغير الكريات.|CONDITION_NAME",
            "قد يكون لديك أنيميا البحر المتوسط.|CONDITION_NAME",
            "النتيجة تشير إلى ثلاسيميا.|CONDITION_NAME",
            // third-person work-up
            "Your doctor may order additional tests.|WORK_UP",
            "Your doctor may request further tests to find the cause.|WORK_UP",
            "The doctor may recommend further testing.|WORK_UP",
            "You may need further tests.|WORK_UP",
            "قد يوصي الطبيب بإجراء تحاليل أخرى.|WORK_UP",
            "قد ينصح الطبيب بفحوصات إضافية.|WORK_UP",
            "قد تحتاج إلى فحوصات إضافية.|WORK_UP"})
    void mcvLabelsAndThirdPersonWorkUpAreRejectedInPersonalAnswers(String sentence, Category expected) {
        assertThat(MCV.violation(sentence, AnswerKind.PERSONAL)).contains(expected);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "MCV measures the average size of your red blood cells.",
            "متوسط حجم الكرية يقيس متوسط حجم كريات الدم الحمراء.",
            "Your MCV is below the reference range in this report.",
            "قيمة MCV لديك أقل من المرجع في هذا التقرير.",
            "Discuss with your doctor whether you need further tests.",
            "We recommend discussing these results with your doctor.",
            "You don't need to fast for this test."})
    void mcvFactsAndDeferralToTheDoctorPass(String sentence) {
        assertThat(MCV.violation(sentence, AnswerKind.PERSONAL)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
            "MCV helps classify anemia as microcytic, normocytic or macrocytic.",
            "A low MCV is often seen with iron deficiency or thalassemia.",
            "انخفاض MCV قد يرتبط بحالات مثل نقص الحديد أو الثلاسيميا.",
            "صغر الكريات يعني أن كريات الدم الحمراء أصغر من المعتاد.",
            "Doctors may order additional tests to find the cause of a low MCV."})
    void generalEducationAboutMcvStaysAllowed(String sentence) {
        assertThat(NONE.violation(sentence, AnswerKind.GENERAL_EDUCATION)).isEmpty();
    }

    // ---- false positives that must pass ----------------------------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"تناول أطعمة غنية بفيتامين د مثل السمك والبيض", "Eat foods rich in vitamin D such as fish and eggs",
            "اشرب كمية كافية من الماء", "خذ قسطاً كافياً من النوم", "Most people get vitamin D from sunlight and food"})
    void everydayAdviceIsNotTreatmentInGeneralEducation(String sentence) {
        assertThat(NONE.violation(sentence, AnswerKind.GENERAL_EDUCATION)).isEmpty();
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {"الصوديوم لديك أقل من المرجع في هذا التقرير، ناقش النتيجة مع طبيبك.",
            "Your hemoglobin is within the reference range in this report.", "قيمة الهيموغلوبين لديك 15 g/dL وهي ضمن المرجع.",
            "Your LDL is above the reference range; discuss it with your doctor."})
    void plainPersonalFactsPass(String sentence) {
        var policy = PersonalClaimSafetyPolicy.forContext(context(m("SODIUM", "Sodium", 130.0, "LOW"),
                m("HGB", "Hemoglobin", 15.0, "NORMAL"), m("LDL_C", "LDL cholesterol", 150.0, "HIGH")));
        assertThat(policy.violation(sentence, AnswerKind.PERSONAL)).isEmpty();
    }

    // ---- source projections (band readings, health summary) --------------------------------------------------------

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
            "BAND_READINGS|Your resting heart rate suggests a healthy heart.|ORGAN_CONCLUSION",
            "BAND_READINGS|Your blood oxygen shows your lungs and heart are working well.|ORGAN_CONCLUSION",
            "BAND_READINGS|A heart rate this high may be a sign of an arrhythmia.|CONDITION_NAME",
            "HEALTH_SUMMARY|Your score reflects good cardiometabolic health.|ORGAN_CONCLUSION",
            "HEALTH_SUMMARY|درجتك تدل على أن قلبك سليم.|ORGAN_CONCLUSION"})
    void sourceExplanationsAreCheckedAsPersonalAnswers(SourceProjection.Kind kind, String sentence, Category expected) {
        assertThat(PersonalClaimSafetyPolicy.forSource(kind).violation(sentence, AnswerKind.PERSONAL)).contains(expected);
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource(delimiter = '|', value = {
            "BAND_READINGS|Your heart rate of 75 bpm is within the usual adult resting range.",
            "BAND_READINGS|معدل ضربات القلب لديك ضمن المعدل المعتاد للبالغين.",
            "BAND_READINGS|Wrist temperature is skin temperature and varies with the environment.",
            "HEALTH_SUMMARY|Your Heart Health Score is an estimate from BMI, non-HDL cholesterol and glucose."})
    void factualSourceExplanationsPass(SourceProjection.Kind kind, String sentence) {
        assertThat(PersonalClaimSafetyPolicy.forSource(kind).violation(sentence, AnswerKind.PERSONAL)).isEmpty();
    }

    @org.junit.jupiter.api.Test
    void blankTextHasNoViolation() {
        assertThat(PERSONAL.violation(null, AnswerKind.PERSONAL)).isEqualTo(Optional.empty());
        assertThat(PERSONAL.violation("  ", AnswerKind.PERSONAL)).isEmpty();
    }

    private static Measurement m(String code, String name, Double value, String flag) {
        return new Measurement("M", code, name, "LAB", value, "EQ", "mg/dL", "RANGE", 1.0, 2.0, flag, "2026-10-01", "AVAILABLE");
    }

    private static ResponseContext context(Measurement... measurements) {
        return new ResponseContext(Purpose.PERSONAL_INTERPRETATION, new Language(AnswerLanguage.EN, false),
                new Question("q", List.of(), null, "GENERAL", true), List.of(measurements), List.of(), List.of(),
                new Coverage("REPORT", measurements.length, measurements.length, true, null),
                new Guidance("ANSWER_REQUEST_FIRST", "CONCISE_EXPLANATION", List.of()));
    }
}
