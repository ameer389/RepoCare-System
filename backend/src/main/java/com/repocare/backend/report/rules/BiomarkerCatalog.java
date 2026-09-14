package com.repocare.backend.report.rules;

import com.repocare.backend.firebase.document.DetectedReportType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public final class BiomarkerCatalog {

    private final List<BiomarkerDefinition> definitions;
    private final Map<DetectedReportType, List<BiomarkerDefinition>> byPanel;
    private final Map<DetectedReportType, Map<String, BiomarkerDefinition>> byCode;
    private final Map<DetectedReportType, Map<String, BiomarkerDefinition>> byAlias;

    public BiomarkerCatalog() {
        this(definitions());
    }

    BiomarkerCatalog(List<BiomarkerDefinition> definitions) {
        this.definitions = List.copyOf(definitions);
        this.byPanel = byPanel(this.definitions);
        this.byCode = byCode(this.definitions);
        this.byAlias = byAlias(this.definitions);
        validate();
    }

    public List<BiomarkerDefinition> all() {
        return definitions;
    }

    public List<BiomarkerDefinition> byPanel(DetectedReportType panelType) {
        return byPanel.getOrDefault(panelType, List.of());
    }

    public Optional<BiomarkerDefinition> find(DetectedReportType panelType, String code) {
        if (panelType == null || code == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byCode.getOrDefault(panelType, Map.of()).get(code));
    }

    public Optional<BiomarkerDefinition> resolveAlias(DetectedReportType panelType, String alias) {
        if (panelType == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(byAlias.getOrDefault(panelType, Map.of()).get(AliasNormalizer.normalize(alias)));
    }

    private void validate() {
        Map<String, BiomarkerDefinition> codes = new LinkedHashMap<>();
        for (BiomarkerDefinition definition : definitions) {
            BiomarkerDefinition previous = codes.put(definition.panelType() + ":" + definition.code(), definition);
            if (previous != null) {
                throw new IllegalStateException("Duplicate biomarker code in panel: " + definition.code());
            }
        }
        for (DetectedReportType panelType : DetectedReportType.values()) {
            List<BiomarkerDefinition> panelDefinitions = byPanel(panelType);
            for (int index = 0; index < panelDefinitions.size(); index++) {
                if (panelDefinitions.get(index).order() != index + 1) {
                    throw new IllegalStateException("Non-contiguous biomarker order for panel: " + panelType);
                }
            }
        }
    }

    private static Map<DetectedReportType, List<BiomarkerDefinition>> byPanel(List<BiomarkerDefinition> definitions) {
        Map<DetectedReportType, List<BiomarkerDefinition>> grouped = new EnumMap<>(DetectedReportType.class);
        for (BiomarkerDefinition definition : definitions) {
            grouped.computeIfAbsent(definition.panelType(), ignored -> new ArrayList<>()).add(definition);
        }
        Map<DetectedReportType, List<BiomarkerDefinition>> immutable = new EnumMap<>(DetectedReportType.class);
        grouped.forEach((panel, panelDefinitions) -> immutable.put(panel, List.copyOf(panelDefinitions)));
        return Map.copyOf(immutable);
    }

    private static Map<DetectedReportType, Map<String, BiomarkerDefinition>> byCode(List<BiomarkerDefinition> definitions) {
        Map<DetectedReportType, Map<String, BiomarkerDefinition>> indexed = new EnumMap<>(DetectedReportType.class);
        for (BiomarkerDefinition definition : definitions) {
            indexed.computeIfAbsent(definition.panelType(), ignored -> new LinkedHashMap<>())
                    .put(definition.code(), definition);
        }
        return immutableNested(indexed);
    }

    private static Map<DetectedReportType, Map<String, BiomarkerDefinition>> byAlias(List<BiomarkerDefinition> definitions) {
        Map<DetectedReportType, Map<String, BiomarkerDefinition>> indexed = new EnumMap<>(DetectedReportType.class);
        Map<DetectedReportType, List<String>> ambiguous = new EnumMap<>(DetectedReportType.class);
        for (BiomarkerDefinition definition : definitions) {
            for (String alias : definition.aliases()) {
                String normalizedAlias = AliasNormalizer.normalize(alias);
                Map<String, BiomarkerDefinition> panelAliases = indexed.computeIfAbsent(
                        definition.panelType(),
                        ignored -> new LinkedHashMap<>());
                BiomarkerDefinition previous = panelAliases.putIfAbsent(normalizedAlias, definition);
                if (previous != null && !previous.code().equals(definition.code())) {
                    panelAliases.remove(normalizedAlias);
                    ambiguous.computeIfAbsent(definition.panelType(), ignored -> new ArrayList<>()).add(normalizedAlias);
                }
            }
        }
        ambiguous.forEach((panel, aliases) -> aliases.forEach(alias -> indexed.getOrDefault(panel, Map.of()).remove(alias)));
        return immutableNested(indexed);
    }

    private static Map<DetectedReportType, Map<String, BiomarkerDefinition>> immutableNested(
            Map<DetectedReportType, Map<String, BiomarkerDefinition>> source
    ) {
        Map<DetectedReportType, Map<String, BiomarkerDefinition>> immutable = new EnumMap<>(DetectedReportType.class);
        source.forEach((panel, values) -> immutable.put(panel, Map.copyOf(values)));
        return Map.copyOf(immutable);
    }

    private static List<BiomarkerDefinition> definitions() {
        List<BiomarkerDefinition> definitions = new ArrayList<>();
        cbc(definitions);
        lft(definitions);
        kft(definitions);
        lipid(definitions);
        glucose(definitions);
        return definitions;
    }

    private static void cbc(List<BiomarkerDefinition> d) {
        add(d, "HGB", "Hemoglobin", DetectedReportType.CBC, "g/dL", 1, true, "Hemoglobin", "Haemoglobin", "Hb", "Hgb", "HGB");
        add(d, "RBC", "Red Blood Cell Count", DetectedReportType.CBC, "10^6/\u00b5L", 2, true, "RBC", "RBC Count", "RBCs Count", "Red cell count", "Red Blood Cell Count", "Erythrocytes", "Erythrocyte Count", "Total RBC Count");
        add(d, "HCT", "Hematocrit", DetectedReportType.CBC, "%", 3, true, "HCT", "Hematocrit", "Haematocrit", "PCV", "Packed Cell Volume");
        add(d, "MCV", "Mean Corpuscular Volume", DetectedReportType.CBC, "fL", 4, true, "MCV", "Mean Corpuscular Volume", "Mean Cell Volume");
        add(d, "MCH", "Mean Corpuscular Hemoglobin", DetectedReportType.CBC, "pg", 5, false, "MCH", "Mean Corpuscular Hemoglobin", "Mean Corpuscular Haemoglobin", "Mean Cell Hemoglobin");
        add(d, "MCHC", "Mean Corpuscular Hemoglobin Concentration", DetectedReportType.CBC, "g/dL", 6, false, "MCHC", "Mean Corpuscular Hemoglobin Concentration", "Mean Cell Hemoglobin Concentration");
        add(d, "WBC", "White Blood Cell Count", DetectedReportType.CBC, "10^3/\u00b5L", 7, true, "WBC", "WBC Count", "WBCs - Total", "White cell count", "Total Leucocytic Count", "White Blood Cell Count", "TLC", "Total Leukocyte Count", "Total Leucocyte Count");
        add(d, "PLT", "Platelet Count", DetectedReportType.CBC, "10^3/\u00b5L", 8, true, "PLT", "Platelets", "Platelet Count");
        add(d, "NEUT_PCT", "Neutrophils", DetectedReportType.CBC, "%", 9, false, "Neutrophil", "Neutrophils", "NEUT", "NEU", "Neutrophils %");
        add(d, "LYMPH_PCT", "Lymphocytes", DetectedReportType.CBC, "%", 10, false, "Lymphocyte", "Lymphocytes", "LYMPH", "LYM");
        add(d, "MONO_PCT", "Monocytes", DetectedReportType.CBC, "%", 11, false, "Monocyte", "Monocytes", "MONO", "MON");
        add(d, "EOS_PCT", "Eosinophils", DetectedReportType.CBC, "%", 12, false, "Eosinophil", "Eosinophils", "EOS");
        add(d, "BASO_PCT", "Basophils", DetectedReportType.CBC, "%", 13, false, "Basophil", "Basophils", "BASO");
        add(d, "RDW_CV", "Red Cell Distribution Width - CV", DetectedReportType.CBC, "%", 14, true,
                "RDW-CV", "RDW CV", "RDWcv");
        add(d, "RDW_SD", "Red Cell Distribution Width - SD", DetectedReportType.CBC, "fL", 15, false, "RDW-SD", "RDW SD", "RDWsd");
        add(d, "MPV", "Mean Platelet Volume", DetectedReportType.CBC, "fL", 16, false, "MPV", "Mean Platelet Volume");
        add(d, "PDW_CV", "Platelet Distribution Width - CV", DetectedReportType.CBC, "%", 17, false, "PDW-CV", "PDW CV", "PDW", "Platelet Distribution Width CV");
        add(d, "PCT", "Plateletcrit", DetectedReportType.CBC, "%", 18, false, "PCT", "Plateletcrit");
        add(d, "NEUT_ABS", "Absolute Neutrophil Count", DetectedReportType.CBC, "10^3/\u00b5L", 19, true, "Absolute Neutrophil Count", "ANC", "NEUT#", "NEU#");
        add(d, "LYMPH_ABS", "Absolute Lymphocyte Count", DetectedReportType.CBC, "10^3/\u00b5L", 20, true, "Absolute Lymphocyte Count", "ALC", "LYMPH#", "LYM#");
        add(d, "MONO_ABS", "Absolute Monocyte Count", DetectedReportType.CBC, "10^3/\u00b5L", 21, true, "Absolute Monocyte Count", "MONO#", "MON#");
        add(d, "EOS_ABS", "Absolute Eosinophil Count", DetectedReportType.CBC, "10^3/\u00b5L", 22, true, "Absolute Eosinophil Count", "AEC", "EOS#");
        add(d, "BASO_ABS", "Absolute Basophil Count", DetectedReportType.CBC, "10^3/\u00b5L", 23, true, "Absolute Basophil Count", "BASO#");
    }

    private static void lft(List<BiomarkerDefinition> d) {
        add(d, "ALT", "Alanine Aminotransferase", DetectedReportType.LFT, "U/L", 1, true, "ALT", "SGPT", "GPT", "Alanine Aminotransferase", "Alanine Transaminase");
        add(d, "AST", "Aspartate Aminotransferase", DetectedReportType.LFT, "U/L", 2, true, "AST", "SGOT", "GOT", "Aspartate Aminotransferase", "Aspartate Transaminase");
        add(d, "ALP", "Alkaline Phosphatase", DetectedReportType.LFT, "U/L", 3, true, "ALP", "Alkaline Phosphatase", "Serum Alkaline Phosphatase", "Alk Phos", "ALK PHOS", "ALK");
        add(d, "GGT", "Gamma-Glutamyl Transferase", DetectedReportType.LFT, "U/L", 4, true, "GGT", "GGTP", "Gamma-GT", "Gamma GT", "Gamma-Glutamyl Transferase", "Gamma-Glutamyl Transpeptidase");
        add(d, "BILIRUBIN_TOTAL", "Total Bilirubin", DetectedReportType.LFT, "mg/dL", 5, true, "Total Bilirubin", "Bilirubin Total", "Bilirubin (Total)", "Serum Bilirubin (Total)", "T. Bilirubin", "TBIL");
        add(d, "BILIRUBIN_DIRECT", "Direct Bilirubin", DetectedReportType.LFT, "mg/dL", 6, true, "Direct Bilirubin", "Bilirubin Direct", "Bilirubin (Direct)", "Serum Bilirubin (Direct)", "D. Bilirubin", "DBIL");
        add(d, "BILIRUBIN_INDIRECT", "Indirect Bilirubin", DetectedReportType.LFT, "mg/dL", 7, false, "Indirect Bilirubin", "Bilirubin Indirect", "Serum Bilirubin (Indirect)", "I. Bilirubin", "IBIL");
        add(d, "TOTAL_PROTEIN", "Total Protein", DetectedReportType.LFT, "g/dL", 8, true, "Total Protein", "Protein Total", "Serum Total Protein", "Serum Protein", "TP");
        add(d, "ALBUMIN", "Albumin", DetectedReportType.LFT, "g/dL", 9, true, "Albumin", "Serum Albumin", "ALB");
        add(d, "GLOBULIN", "Globulin", DetectedReportType.LFT, "g/dL", 10, false, "Globulin", "Serum Globulin", "GLOB");
        add(d, "AG_RATIO", "Albumin/Globulin Ratio", DetectedReportType.LFT, null, 11, false, "A/G Ratio", "A:G Ratio", "Albumin/Globulin Ratio", "Alb/Glo Ratio", "Alb/Glob Ratio");
        add(d, "AST_ALT_RATIO", "AST/ALT Ratio", DetectedReportType.LFT, null, 12, false, "AST/ALT Ratio", "AST:ALT Ratio", "SGOT/SGPT Ratio", "GOT/GPT Ratio");
    }

    private static void kft(List<BiomarkerDefinition> d) {
        add(d, "CREATININE", "Creatinine", DetectedReportType.KFT, "mg/dL", 1, true, "Creatinine", "Serum Creatinine", "Creatinine Serum", "Creat", "CR");
        add(d, "EGFR", "Estimated Glomerular Filtration Rate", DetectedReportType.KFT, "mL/min/1.73m\u00b2", 2, true, "eGFR", "Estimated GFR", "Estimated Glomerular Filtration Rate");
        add(d, "UREA", "Urea", DetectedReportType.KFT, "mg/dL", 3, false, "Urea", "Serum Urea", "Blood Urea", "Urea Serum");
        add(d, "BUN", "Blood Urea Nitrogen", DetectedReportType.KFT, "mg/dL", 4, true, "BUN", "Blood Urea Nitrogen", "Urea Nitrogen");
        add(d, "URIC_ACID", "Uric Acid", DetectedReportType.KFT, "mg/dL", 5, true, "Uric Acid", "Serum Uric Acid", "Uric Acid Serum", "Urate");
        add(d, "SODIUM", "Sodium", DetectedReportType.KFT, "mmol/L", 6, true, "Sodium", "Serum Sodium", "Sodium Serum", "Na", "Na+");
        add(d, "POTASSIUM", "Potassium", DetectedReportType.KFT, "mmol/L", 7, true, "Potassium", "Serum Potassium", "Potassium Serum", "K", "K+");
        add(d, "CHLORIDE", "Chloride", DetectedReportType.KFT, "mmol/L", 8, true, "Chloride", "Serum Chloride", "Chloride Serum", "Cl", "Cl-");
        add(d, "BICARBONATE", "Bicarbonate", DetectedReportType.KFT, "mmol/L", 9, true, "Bicarbonate", "Serum Bicarbonate", "HCO3", "HCO3-", "CO2 Total");
        add(d, "CALCIUM", "Calcium, Total", DetectedReportType.KFT, "mg/dL", 10, true, "Calcium", "Total Calcium", "Serum Calcium", "Calcium Total", "Ca");
        add(d, "PHOSPHORUS", "Phosphorus, Inorganic", DetectedReportType.KFT, "mg/dL", 11, true, "Phosphorus", "Phosphorous", "Inorganic Phosphorus", "Serum Phosphorus", "Inorganic Phosphate", "Phosphate");
        add(d, "UREA_CREATININE_RATIO", "Urea/Creatinine Ratio", DetectedReportType.KFT, null, 12, false, "Urea/Creatinine Ratio", "Urea/Creatinine", "Urea/Cr Ratio");
        add(d, "BUN_CREATININE_RATIO", "BUN/Creatinine Ratio", DetectedReportType.KFT, null, 13, false, "BUN/Creatinine Ratio", "BUN/Creatinine", "BUN/Cr Ratio");
    }

    private static void lipid(List<BiomarkerDefinition> d) {
        add(d, "TOTAL_CHOLESTEROL", "Total Cholesterol", DetectedReportType.LIPID_PROFILE, "mg/dL", 1, true, "Total Cholesterol", "Serum Total Cholesterol", "Cholesterol Total", "Serum Cholesterol", "Total Chol", "TC", "Cholesterol");
        add(d, "TRIGLYCERIDES", "Triglycerides", DetectedReportType.LIPID_PROFILE, "mg/dL", 2, true, "Triglycerides", "Serum Triglycerides", "Triglyceride", "TG", "Trigs");
        add(d, "HDL_C", "HDL Cholesterol", DetectedReportType.LIPID_PROFILE, "mg/dL", 3, true, "HDL", "HDL-C", "HDL Cholesterol", "High-Density Lipoprotein Cholesterol");
        add(d, "LDL_C", "LDL Cholesterol", DetectedReportType.LIPID_PROFILE, "mg/dL", 4, true, "LDL", "LDL-C", "LDL Cholesterol", "Low-Density Lipoprotein Cholesterol");
        add(d, "VLDL_C", "VLDL Cholesterol", DetectedReportType.LIPID_PROFILE, "mg/dL", 5, false, "VLDL", "V.LDL", "VLDL-C", "VLDL Cholesterol", "V.LDL-Cholestrol", "Very-Low-Density Lipoprotein Cholesterol");
        add(d, "NON_HDL_C", "Non-HDL Cholesterol", DetectedReportType.LIPID_PROFILE, "mg/dL", 6, true, "Non-HDL", "Non HDL", "Non-HDL Cholesterol", "NHDL", "NHDL-C");
        add(d, "CHOL_HDL_RATIO", "Total Cholesterol / HDL Ratio", DetectedReportType.LIPID_PROFILE, null, 7, false, "Cholesterol/HDL Ratio", "Total Cholesterol/HDL Ratio", "Total Cholesterol/HDL", "T.Cholesterol/HDL Cholesterol", "TC/HDL", "Chol/HDL Ratio");
        add(d, "LDL_HDL_RATIO", "LDL / HDL Ratio", DetectedReportType.LIPID_PROFILE, null, 8, false, "LDL/HDL Ratio", "LDL/HDL", "LDL:HDL Ratio");
    }

    private static void glucose(List<BiomarkerDefinition> d) {
        add(d, "GLUCOSE_FASTING", "Fasting Blood Glucose", DetectedReportType.BLOOD_GLUCOSE, "mg/dL", 1, true, "Fasting Glucose", "Fasting Blood Glucose", "Fasting Plasma Glucose", "Fasting Blood Sugar", "FBS", "FBG", "Glucose Fasting");
        add(d, "GLUCOSE_RANDOM", "Random Blood Glucose", DetectedReportType.BLOOD_GLUCOSE, "mg/dL", 2, true, "Random Glucose", "Random Blood Glucose", "Random Blood Sugar", "RBS", "RBG", "Glucose Random");
        add(d, "GLUCOSE_UNSPECIFIED", "Blood Glucose", DetectedReportType.BLOOD_GLUCOSE, "mg/dL", 3, false, "Glucose", "Blood Glucose", "Blood Sugar", "Plasma Glucose", "Serum Glucose");
        add(d, "HBA1C", "Hemoglobin A1c", DetectedReportType.BLOOD_GLUCOSE, "%", 4, true, "HbA1c", "Hb A1c", "HgbA1c", "Hemoglobin A1c", "Glycated Hemoglobin", "Glycosylated Hemoglobin", "A1c");
        add(d, "GLUCOSE_POSTPRANDIAL_2H", "2-Hour Postprandial Glucose", DetectedReportType.BLOOD_GLUCOSE, "mg/dL", 5, false, "2-Hour Postprandial Glucose", "2H PP Glucose", "PPBS", "PPBS 2hr", "2 Hours PP");
    }

    private static void add(
            List<BiomarkerDefinition> definitions,
            String code,
            String displayName,
            DetectedReportType panel,
            String unit,
            int order,
            boolean fallback,
            String... aliases
    ) {
        definitions.add(new BiomarkerDefinition(code, displayName, panel, unit, order, List.of(aliases), fallback));
    }
}
