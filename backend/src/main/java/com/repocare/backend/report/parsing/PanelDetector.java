package com.repocare.backend.report.parsing;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.BiomarkerDefinition;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

public final class PanelDetector {

    private static final Set<String> CBC_CORE = Set.of("HGB", "RBC", "HCT", "MCV", "MCH", "MCHC", "WBC", "PLT");
    private static final Set<String> CBC_DIFFERENTIAL = Set.of(
            "NEUT_PCT", "LYMPH_PCT", "MONO_PCT", "EOS_PCT", "BASO_PCT",
            "NEUT_ABS", "LYMPH_ABS", "MONO_ABS", "EOS_ABS", "BASO_ABS");
    private static final Set<String> LFT_ANCHORS = Set.of(
            "ALT", "AST", "ALP", "GGT", "BILIRUBIN_TOTAL", "BILIRUBIN_DIRECT", "BILIRUBIN_INDIRECT");
    private static final Set<String> LIPID_CORE = Set.of("TOTAL_CHOLESTEROL", "TRIGLYCERIDES", "HDL_C", "LDL_C");

    private final BiomarkerCatalog catalog = new BiomarkerCatalog();
    private final ReportRowExtractor rowExtractor = new ReportRowExtractor(catalog);

    public PanelDetectionResult detect(NormalizedDocument document) {
        if (document == null || document.lines().isEmpty()) {
            return new PanelDetectionResult(Set.of(), Map.of());
        }
        EnumSet<DetectedReportType> detected = EnumSet.noneOf(DetectedReportType.class);
        EnumMap<DetectedReportType, List<DetectionEvidence>> evidence = new EnumMap<>(DetectedReportType.class);
        for (DetectedReportType panelType : DetectedReportType.values()) {
            List<ParsedRow> rows = rowExtractor.extract(document, panelType);
            addBlockedEvidence(document, panelType, rows, evidence);
            if (hasFastPath(document, panelType, rows, evidence) || hasClusterPath(document, panelType, rows, evidence)) {
                detected.add(panelType);
            }
        }
        return new PanelDetectionResult(detected, evidence);
    }

    private boolean hasFastPath(
            NormalizedDocument document,
            DetectedReportType panelType,
            List<ParsedRow> rows,
            Map<DetectedReportType, List<DetectionEvidence>> evidence
    ) {
        for (NormalizedLine line : document.lines()) {
            if (isHeading(panelType, line.text())) {
                for (ParsedRow row : rows) {
                    if (!row.blocked()
                            && row.line().pageNumber() == line.pageNumber()
                            && row.line().lineNumber() > line.lineNumber()
                            && row.line().lineNumber() <= line.lineNumber() + 12
                            && detectionAllowed(panelType, row, document, true)) {
                        addEvidence(evidence, new DetectionEvidence(panelType, DetectionEvidenceKind.EXPLICIT_HEADER,
                                line.text(), line.pageNumber(), line.lineNumber(), "explicit-header"));
                        addEvidence(evidence, new DetectionEvidence(panelType, DetectionEvidenceKind.STRONG_ANALYTE,
                                row.candidate().rawLabel(), row.line().pageNumber(), row.line().lineNumber(), row.definition().code()));
                        return true;
                    }
                }
            }
        }
        if (panelType == DetectedReportType.BLOOD_GLUCOSE) {
            for (ParsedRow row : rows) {
                if (!row.blocked() && isStrongBloodGlucose(row, document)) {
                    addEvidence(evidence, new DetectionEvidence(panelType, DetectionEvidenceKind.STRONG_ANALYTE,
                            row.candidate().rawLabel(), row.line().pageNumber(), row.line().lineNumber(), row.definition().code()));
                    return true;
                }
            }
        }
        return false;
    }

    private boolean hasClusterPath(
            NormalizedDocument document,
            DetectedReportType panelType,
            List<ParsedRow> rows,
            Map<DetectedReportType, List<DetectionEvidence>> evidence
    ) {
        for (LocalBlock block : localBlocks(document, rows)) {
            List<ParsedRow> usableRows = block.rows().stream()
                    .filter(row -> !row.blocked())
                    .filter(row -> detectionAllowed(panelType, row, document, false))
                    .toList();
            Set<String> codes = usableRows.stream().map(row -> row.definition().code()).collect(Collectors.toSet());
            boolean detected = switch (panelType) {
                case CBC -> cbcCluster(codes);
                case LFT -> lftCluster(codes);
                case KFT -> kftCluster(codes);
                case LIPID_PROFILE -> lipidCluster(codes);
                case BLOOD_GLUCOSE -> false;
            };
            if (!detected) {
                continue;
            }
            for (ParsedRow row : usableRows) {
                addEvidence(evidence, new DetectionEvidence(panelType, DetectionEvidenceKind.CONTEXTUAL_ANALYTE_GROUP,
                        row.candidate().rawLabel(), row.line().pageNumber(), row.line().lineNumber(), row.definition().code()));
            }
            return true;
        }
        return false;
    }

    private boolean cbcCluster(Set<String> codes) {
        long coreCount = codes.stream().filter(CBC_CORE::contains).count();
        long differentialCount = codes.stream().filter(CBC_DIFFERENTIAL::contains).count();
        return codes.size() >= 3 && (coreCount >= 2 || (codes.contains("WBC") && differentialCount >= 2));
    }

    private boolean lftCluster(Set<String> codes) {
        long anchorCount = codes.stream().filter(LFT_ANCHORS::contains).count();
        return codes.size() >= 3 && anchorCount >= 2;
    }

    private boolean kftCluster(Set<String> codes) {
        Set<String> families = EnumSet.noneOf(RenalAnchorFamily.class).stream().map(Enum::name).collect(Collectors.toSet());
        if (codes.contains("CREATININE") || codes.contains("EGFR")) {
            families.add(RenalAnchorFamily.FILTRATION.name());
        }
        if (codes.contains("UREA") || codes.contains("BUN")) {
            families.add(RenalAnchorFamily.NITROGEN.name());
        }
        if (codes.contains("URIC_ACID")) {
            families.add(RenalAnchorFamily.URATE.name());
        }
        return codes.size() >= 3 && families.size() >= 2;
    }

    private boolean lipidCluster(Set<String> codes) {
        return codes.stream().filter(LIPID_CORE::contains).distinct().count() >= 2;
    }

    private boolean detectionAllowed(DetectedReportType panelType, ParsedRow row, NormalizedDocument document, boolean headed) {
        String code = row.definition().code();
        if (panelType == DetectedReportType.CBC && code.equals("PCT") && !headed) {
            String nearby = ReportRowExtractor.nearbyText(document, row.line(), 2);
            return ReportRowExtractor.normalizeForAlias(nearby).contains("platelet");
        }
        if (panelType == DetectedReportType.BLOOD_GLUCOSE && code.equals("GLUCOSE_UNSPECIFIED")) {
            return ReportRowExtractor.hasBloodChemistryContext(document, row.line());
        }
        if (panelType == DetectedReportType.BLOOD_GLUCOSE && code.equals("GLUCOSE_POSTPRANDIAL_2H")) {
            String normalized = ReportRowExtractor.normalizeForAlias(row.line().text());
            return !normalized.contains("ogtt") && (normalized.startsWith("ppbs ")
                    || normalized.contains("2-hour") || normalized.contains("2h ")
                    || normalized.contains("2 hours") || normalized.contains("2hr"));
        }
        return true;
    }

    private boolean isStrongBloodGlucose(ParsedRow row, NormalizedDocument document) {
        String code = row.definition().code();
        if (code.equals("GLUCOSE_UNSPECIFIED")) {
            return ReportRowExtractor.hasBloodChemistryContext(document, row.line());
        }
        if (code.equals("GLUCOSE_POSTPRANDIAL_2H")) {
            return detectionAllowed(DetectedReportType.BLOOD_GLUCOSE, row, document, false);
        }
        return Set.of("GLUCOSE_FASTING", "GLUCOSE_RANDOM", "HBA1C").contains(code);
    }

    private boolean isHeading(DetectedReportType panelType, String text) {
        String normalized = ReportRowExtractor.normalizeForAlias(text);
        if (!isHeadingLikeLine(normalized)) {
            return false;
        }
        return switch (panelType) {
            case CBC -> equalsAny(normalized, "cbc", "complete blood count", "complete blood cell count",
                    "cbc with differential", "complete blood count with differential", "complete blood picture",
                    "full blood count", "fbc");
            case LFT -> equalsAny(normalized, "lft", "liver function test", "liver function tests",
                    "liver function panel", "liver profile", "hepatic function panel", "hepatic function tests",
                    "liver enzymes");
            case KFT -> equalsAny(normalized, "kft", "kidney function test", "kidney function tests",
                    "kidney function panel", "kidney profile", "renal function test", "renal function tests",
                    "renal function panel", "renal profile", "kidney function & electrolytes",
                    "kidney function & minerals");
            case LIPID_PROFILE -> equalsAny(normalized, "lipid profile", "lipid panel", "lipid screen",
                    "lipid studies", "lipid & heart profile");
            case BLOOD_GLUCOSE -> equalsAny(normalized, "blood glucose", "blood glucose test", "blood sugar", "glucose test", "hba1c");
        };
    }

    private boolean isAnyClearSectionHeading(String text) {
        String normalized = ReportRowExtractor.normalizeForAlias(text);
        return isHeadingLikeLine(normalized)
                && (isHeading(DetectedReportType.CBC, text)
                || isHeading(DetectedReportType.LFT, text)
                || isHeading(DetectedReportType.KFT, text)
                || isHeading(DetectedReportType.LIPID_PROFILE, text)
                || isHeading(DetectedReportType.BLOOD_GLUCOSE, text)
                || equalsAny(normalized, "urinalysis", "urine analysis", "thyroid profile", "thyroid function tests",
                "hormone profile", "vitamin profile"));
    }

    private boolean isHeadingLikeLine(String normalized) {
        if (normalized.isBlank() || normalized.length() > 45) {
            return false;
        }
        if (normalized.matches(".*\\d.*")) {
            return false;
        }
        return !normalized.startsWith("history:")
                && !normalized.startsWith("note:")
                && !normalized.startsWith("notes:")
                && !normalized.startsWith("comment:")
                && !normalized.startsWith("comments:")
                && !normalized.startsWith("patient ")
                && !normalized.endsWith(".");
    }

    private boolean equalsAny(String text, String... terms) {
        for (String term : terms) {
            if (text.equals(term) || text.equals(term + ":")) {
                return true;
            }
        }
        return false;
    }

    private List<LocalBlock> localBlocks(NormalizedDocument document, List<ParsedRow> rows) {
        Map<LineKey, ParsedRow> rowsByLine = rows.stream()
                .collect(Collectors.toMap(row -> new LineKey(row.line().pageNumber(), row.line().lineNumber()), row -> row, (first, second) -> first));
        List<LocalBlock> blocks = new ArrayList<>();
        List<ParsedRow> currentRows = new ArrayList<>();
        int currentPage = -1;
        int previousLineNumber = -1;
        Set<Integer> currentLineNumbers = new HashSet<>();
        for (NormalizedLine line : document.lines()) {
            boolean newPage = line.pageNumber() != currentPage;
            boolean blankGap = !newPage && previousLineNumber > 0 && line.lineNumber() > previousLineNumber + 1;
            boolean sectionBreak = !currentRows.isEmpty() && isAnyClearSectionHeading(line.text());
            if (newPage || blankGap || sectionBreak || currentLineNumbers.size() >= 12) {
                addBlock(blocks, currentRows);
                currentRows = new ArrayList<>();
                currentLineNumbers = new HashSet<>();
            }
            currentPage = line.pageNumber();
            previousLineNumber = line.lineNumber();
            ParsedRow row = rowsByLine.get(new LineKey(line.pageNumber(), line.lineNumber()));
            if (row != null) {
                currentRows.add(row);
                currentLineNumbers.add(line.lineNumber());
            }
        }
        addBlock(blocks, currentRows);
        return List.copyOf(blocks);
    }

    private void addBlock(List<LocalBlock> blocks, List<ParsedRow> rows) {
        if (!rows.isEmpty()) {
            blocks.add(new LocalBlock(List.copyOf(rows)));
        }
    }

    private void addBlockedEvidence(
            NormalizedDocument document,
            DetectedReportType panelType,
            List<ParsedRow> rows,
            Map<DetectedReportType, List<DetectionEvidence>> evidence
    ) {
        for (ParsedRow row : rows) {
            if (row.blocked()) {
                addEvidence(evidence, new DetectionEvidence(panelType, DetectionEvidenceKind.BLOCKED_NEGATIVE_SPECIMEN,
                        row.candidate().rawLabel(), row.line().pageNumber(), row.line().lineNumber(), "negative-specimen-context"));
            }
        }
        for (NormalizedLine line : document.lines()) {
            if (!ReportRowExtractor.hasNegativeSpecimen(line.text())) {
                continue;
            }
            String normalized = ReportRowExtractor.normalizeForAlias(line.text());
            for (BiomarkerDefinition definition : catalog.byPanel(panelType)) {
                if (definition.aliases().stream().map(ReportRowExtractor::normalizeForAlias)
                        .anyMatch(alias -> !alias.isBlank() && normalized.contains(alias))) {
                    addEvidence(evidence, new DetectionEvidence(panelType, DetectionEvidenceKind.BLOCKED_NEGATIVE_SPECIMEN,
                            line.text(), line.pageNumber(), line.lineNumber(), "negative-specimen-context"));
                    break;
                }
            }
        }
    }

    private void addEvidence(Map<DetectedReportType, List<DetectionEvidence>> evidence, DetectionEvidence item) {
        evidence.computeIfAbsent(item.panelType(), ignored -> new ArrayList<>()).add(item);
    }

    private enum RenalAnchorFamily {
        FILTRATION,
        NITROGEN,
        URATE
    }

    private record LineKey(int pageNumber, int lineNumber) {
    }

    private record LocalBlock(List<ParsedRow> rows) {
    }
}
