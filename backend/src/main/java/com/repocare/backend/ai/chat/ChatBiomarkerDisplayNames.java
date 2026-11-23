package com.repocare.backend.ai.chat;

import com.repocare.backend.ai.response.ResponseContext.AnswerLanguage;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Reviewed chat presentation vocabulary; never translate source labels or infer identities. */
public final class ChatBiomarkerDisplayNames {
    public record Names(String english, String arabic) { }
    private static final Map<String, Names> NAMES = load();
    private ChatBiomarkerDisplayNames() { }

    public static Map<String, Names> all() { return NAMES; }

    public static String name(String code, AnswerLanguage language) {
        Names names = NAMES.get(ChatBiomarkerLexicon.storedCode(code));
        if (names == null) throw new IllegalArgumentException("Unknown chat biomarker.");
        return language == AnswerLanguage.AR ? names.arabic() : names.english();
    }

    private static Map<String, Names> load() {
        Map<String, Names> names = new LinkedHashMap<>();
        String table = """
                HGB|Hemoglobin|الهيموغلوبين
                RBC|Red blood cell count|عدد كريات الدم الحمراء
                HCT|Hematocrit|الهيماتوكريت
                MCV|Mean corpuscular volume (MCV)|متوسط حجم كريات الدم الحمراء (MCV)
                MCH|Mean corpuscular hemoglobin (MCH)|متوسط هيموغلوبين الكرية (MCH)
                MCHC|Mean corpuscular hemoglobin concentration (MCHC)|متوسط تركيز هيموغلوبين الكرية (MCHC)
                WBC|White blood cell count|عدد كريات الدم البيضاء
                PLT|Platelet count|عدد الصفائح الدموية
                NEUT_PCT|Neutrophils (%)|نسبة العدلات
                LYMPH_PCT|Lymphocytes (%)|نسبة الخلايا اللمفاوية
                MONO_PCT|Monocytes (%)|نسبة الوحيدات
                EOS_PCT|Eosinophils (%)|نسبة الحمضات
                BASO_PCT|Basophils (%)|نسبة الخلايا القاعدية
                RDW_CV|Red cell distribution width (RDW-CV)|عرض توزيع كريات الدم الحمراء (RDW-CV)
                RDW_SD|Red cell distribution width (RDW-SD)|عرض توزيع كريات الدم الحمراء (RDW-SD)
                MPV|Mean platelet volume (MPV)|متوسط حجم الصفائح (MPV)
                PDW_CV|Platelet distribution width (PDW-CV)|عرض توزيع الصفائح (PDW-CV)
                PCT|Plateletcrit (PCT)|نسبة حجم الصفائح (PCT)
                NEUT_ABS|Absolute neutrophil count|العدد المطلق للعدلات
                LYMPH_ABS|Absolute lymphocyte count|العدد المطلق للخلايا اللمفاوية
                MONO_ABS|Absolute monocyte count|العدد المطلق للوحيدات
                EOS_ABS|Absolute eosinophil count|العدد المطلق للحمضات
                BASO_ABS|Absolute basophil count|العدد المطلق للخلايا القاعدية
                ALT|ALT (Alanine aminotransferase)|إنزيم ALT
                AST|AST (Aspartate aminotransferase)|إنزيم AST
                ALP|Alkaline phosphatase (ALP)|الفوسفاتاز القلوي (ALP)
                GGT|Gamma-glutamyl transferase (GGT)|إنزيم GGT
                BILIRUBIN_TOTAL|Total bilirubin|البيليروبين الكلي
                BILIRUBIN_DIRECT|Direct bilirubin|البيليروبين المباشر
                BILIRUBIN_INDIRECT|Indirect bilirubin|البيليروبين غير المباشر
                TOTAL_PROTEIN|Total protein|البروتين الكلي
                ALBUMIN|Albumin|الألبومين
                GLOBULIN|Globulin|الغلوبولين
                AG_RATIO|Albumin/globulin ratio|نسبة الألبومين إلى الغلوبولين
                AST_ALT_RATIO|AST/ALT ratio|نسبة AST إلى ALT
                CREATININE|Creatinine|الكرياتينين
                EGFR|eGFR|معدل الترشيح الكبيبي المقدر (eGFR)
                UREA|Urea|اليوريا
                BUN|Blood urea nitrogen (BUN)|نيتروجين يوريا الدم (BUN)
                URIC_ACID|Uric acid|حمض اليوريك
                SODIUM|Sodium|الصوديوم
                POTASSIUM|Potassium|البوتاسيوم
                CHLORIDE|Chloride|الكلوريد
                BICARBONATE|Bicarbonate|البيكربونات
                CALCIUM|Calcium|الكالسيوم
                PHOSPHORUS|Phosphorus|الفوسفور
                UREA_CREATININE_RATIO|Urea/creatinine ratio|نسبة اليوريا إلى الكرياتينين
                BUN_CREATININE_RATIO|BUN/creatinine ratio|نسبة نيتروجين يوريا الدم إلى الكرياتينين
                TOTAL_CHOLESTEROL|Total cholesterol|الكوليسترول الكلي
                TRIGLYCERIDES|Triglycerides|الدهون الثلاثية
                HDL_C|HDL cholesterol|الكوليسترول HDL
                LDL_C|LDL cholesterol|الكوليسترول LDL
                VLDL_C|VLDL cholesterol|الكوليسترول VLDL
                NON_HDL_C|Non-HDL cholesterol|الكوليسترول غير HDL
                CHOL_HDL_RATIO|Total cholesterol/HDL ratio|نسبة الكوليسترول الكلي إلى HDL
                LDL_HDL_RATIO|LDL/HDL ratio|نسبة LDL إلى HDL
                GLUCOSE_FASTING|Fasting glucose|سكر الدم الصائم
                GLUCOSE_RANDOM|Random glucose|سكر الدم العشوائي
                GLUCOSE_UNSPECIFIED|Glucose (timing unspecified)|سكر الدم (التوقيت غير محدد)
                HBA1C|HbA1c|السكر التراكمي (HbA1c)
                GLUCOSE_POSTPRANDIAL_2H|Glucose two hours after a meal|سكر الدم بعد الأكل بساعتين
                """;
        table.lines().forEach(line -> {
            String[] columns = line.split("\\|", -1);
            names.put(columns[0], new Names(columns[1], columns[2]));
        });
        return Collections.unmodifiableMap(names);
    }
}
