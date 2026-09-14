package com.repocare.backend.report.structured;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.report.parsing.RawBiomarkerCandidate;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.BiomarkerDefinition;
import com.repocare.backend.report.rules.BiomarkerFlagCalculator;
import com.repocare.backend.report.rules.BiomarkerMeasurement;
import com.repocare.backend.report.rules.CategoricalEvaluation;
import com.repocare.backend.report.rules.DemographicContext;
import com.repocare.backend.report.rules.InterpretationCategory;
import com.repocare.backend.report.rules.InterpretationCategoryResolver;
import com.repocare.backend.report.rules.ReferenceRange;
import com.repocare.backend.report.rules.ReferenceRangeResolver;
import com.repocare.backend.report.rules.ReferenceResolution;
import com.repocare.backend.report.rules.UnitConversionResult;
import com.repocare.backend.report.rules.UnitConversionService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

public final class StructuredReportPipeline {

    private final BiomarkerCatalog catalog;
    private final RawNumericValueParser numericValueParser;
    private final RawReferenceRangeParser referenceRangeParser;
    private final UnitConversionService unitConversionService;
    private final ReferenceRangeResolver referenceRangeResolver;
    private final BiomarkerFlagCalculator flagCalculator;
    private final InterpretationCategoryResolver interpretationCategoryResolver;
    private final StructuredReportValidator validator;

    public StructuredReportPipeline() {
        this(
                new BiomarkerCatalog(),
                new RawNumericValueParser(),
                new RawReferenceRangeParser(),
                new UnitConversionService(),
                new ReferenceRangeResolver(),
                new BiomarkerFlagCalculator(),
                new InterpretationCategoryResolver(),
                new StructuredReportValidator());
    }

    StructuredReportPipeline(
            BiomarkerCatalog catalog,
            RawNumericValueParser numericValueParser,
            RawReferenceRangeParser referenceRangeParser,
            UnitConversionService unitConversionService,
            ReferenceRangeResolver referenceRangeResolver,
            BiomarkerFlagCalculator flagCalculator,
            InterpretationCategoryResolver interpretationCategoryResolver,
            StructuredReportValidator validator
    ) {
        this.catalog = catalog;
        this.numericValueParser = numericValueParser;
        this.referenceRangeParser = referenceRangeParser;
        this.unitConversionService = unitConversionService;
        this.referenceRangeResolver = referenceRangeResolver;
        this.flagCalculator = flagCalculator;
        this.interpretationCategoryResolver = interpretationCategoryResolver;
        this.validator = validator;
    }

    public StructuredReportResult structure(
            List<RawBiomarkerCandidate> candidates,
            Set<DetectedReportType> detectedReportTypes,
            DemographicContext demographics
    ) {
        List<DetectedReportType> orderedPanels = orderedDetectedPanels(detectedReportTypes);
        Map<Key, List<CandidateResult>> grouped = new LinkedHashMap<>();
        for (RawBiomarkerCandidate candidate : candidates == null ? List.<RawBiomarkerCandidate>of() : candidates) {
            if (!orderedPanels.contains(candidate.candidatePanelType())) {
                continue;
            }
            toCandidateResult(candidate, demographics).ifPresent(result -> grouped
                    .computeIfAbsent(new Key(result.definition().panelType(), result.definition().code()), ignored -> new ArrayList<>())
                    .add(result));
        }

        List<StructuredBiomarker> biomarkers = new ArrayList<>();
        boolean hasUsableEvidence = false;
        for (DetectedReportType panelType : orderedPanels) {
            for (BiomarkerDefinition definition : catalog.byPanel(panelType)) {
                StructuredBiomarker biomarker = resolve(
                        definition,
                        grouped.getOrDefault(new Key(panelType, definition.code()), List.of()),
                        demographics);
                if (biomarker.usable()) {
                    hasUsableEvidence = true;
                }
                biomarkers.add(biomarker);
            }
        }

        StructuredReportResult result = new StructuredReportResult(orderedPanels, biomarkers, hasUsableEvidence);
        validator.validate(result);
        return result;
    }

    private Optional<CandidateResult> toCandidateResult(RawBiomarkerCandidate candidate, DemographicContext demographics) {
        Optional<BiomarkerDefinition> definition = catalog.resolveAlias(candidate.candidatePanelType(), candidate.rawLabel());
        if (definition.isEmpty()) {
            return Optional.empty();
        }
        Optional<ParsedNumericValue> parsedValue = numericValueParser.parse(candidate.rawValueText(), candidate.valueComparator());
        if (parsedValue.isEmpty()) {
            return Optional.empty();
        }
        BiomarkerMeasurement rawMeasurement = new BiomarkerMeasurement(
                parsedValue.get().value(),
                parsedValue.get().comparator(),
                candidate.rawUnitText());
        UnitConversionResult normalizedMeasurement = unitConversionService.normalize(definition.get(), rawMeasurement);
        if (!normalizedMeasurement.supported()) {
            return Optional.empty();
        }

        ReferenceRange reportReference = referenceRangeParser.parse(candidate.rawReferenceRangeText(), candidate.rawUnitText(), demographics)
                .map(reference -> unitConversionService.normalizeReference(definition.get(), reference))
                .orElse(null);
        return Optional.of(new CandidateResult(
                definition.get(),
                normalizedMeasurement.measurement(),
                normalizedResolution(definition.get(), parsedValue.get().value(), candidate.rawUnitText()),
                normalizedSourceUnit(candidate.rawUnitText()),
                reportReference,
                candidate.pageNumber(),
                candidate.lineNumber(),
                candidate.rawLabel()));
    }

    private StructuredBiomarker toStructuredBiomarker(
            BiomarkerDefinition definition,
            BiomarkerMeasurement measurement,
            ReferenceResolution referenceResolution,
            DemographicContext demographics
    ) {
        if (referenceResolution.usedCategoricalPolicy()) {
            CategoricalEvaluation evaluation = referenceResolution.categoricalPolicy().evaluate(measurement);
            InterpretationCategory interpretationCategory = interpretationCategoryResolver
                    .resolve(definition, measurement, demographics)
                    .orElse(evaluation.interpretationCategory());
            if (interpretationCategory == InterpretationCategory.UNKNOWN) {
                interpretationCategory = null;
            }
            return new StructuredBiomarker(
                    definition.code(),
                    definition.displayName(),
                    definition.panelType(),
                    measurement.value(),
                    measurement.comparator(),
                    measurement.unit(),
                    null,
                    null,
                    ReferenceRule.NONE,
                    ReferenceSource.NONE,
                    null,
                    evaluation.publicFlag(),
                    interpretationCategory,
                    definition.order(),
                    true,
                    false);
        }

        ReferenceRange referenceRange = referenceResolution.referenceRange();
        String flag = flagCalculator.calculate(measurement, referenceRange);
        return new StructuredBiomarker(
                definition.code(),
                definition.displayName(),
                definition.panelType(),
                measurement.value(),
                measurement.comparator(),
                measurement.unit(),
                referenceRange.minimum(),
                referenceRange.maximum(),
                referenceRange.rule(),
                referenceRange.source(),
                referenceRange.rawRange(),
                flag,
                null,
                definition.order(),
                true,
                false);
    }

    private StructuredBiomarker resolve(BiomarkerDefinition definition, List<CandidateResult> candidates, DemographicContext demographics) {
        if (candidates.isEmpty()) {
            return missing(definition, false);
        }
        if (!measurementsCompatible(candidates)) {
            return missing(definition, true);
        }
        BiomarkerMeasurement measurement = earliest(candidates).measurement();
        ReferenceRange reportReference = resolveReportReference(definition, candidates, demographics);
        ReferenceResolution referenceResolution = referenceRangeResolver.resolve(definition, reportReference, demographics);
        return toStructuredBiomarker(definition, measurement, referenceResolution, demographics);
    }

    private BigDecimal normalizedResolution(BiomarkerDefinition definition, BigDecimal rawValue, String rawUnit) {
        BigDecimal rawResolution = BigDecimal.ONE.scaleByPowerOfTen(-Math.max(0, rawValue.scale()));
        UnitConversionResult converted = unitConversionService.normalize(
                definition,
                new BiomarkerMeasurement(rawResolution, com.repocare.backend.firebase.document.ValueComparator.EQ, rawUnit));
        return converted.supported() ? converted.measurement().value().abs() : null;
    }

    private String normalizedSourceUnit(String rawUnit) {
        return rawUnit == null ? "" : rawUnit.toLowerCase(java.util.Locale.ROOT)
                .replace('\u00b5', 'u')
                .replace('\u03bc', 'u')
                .replaceAll("\\s+", "")
                .trim();
    }

    private boolean measurementsCompatible(List<CandidateResult> candidates) {
        for (int leftIndex = 0; leftIndex < candidates.size(); leftIndex++) {
            for (int rightIndex = leftIndex + 1; rightIndex < candidates.size(); rightIndex++) {
                if (!measurementsCompatible(candidates.get(leftIndex), candidates.get(rightIndex))) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean measurementsCompatible(CandidateResult left, CandidateResult right) {
        if (MeasurementFingerprint.from(left.measurement()).equals(MeasurementFingerprint.from(right.measurement()))) {
            return true;
        }
        if (Objects.equals(left.sourceUnit(), right.sourceUnit())
                || left.resolution() == null
                || right.resolution() == null
                || left.measurement().comparator() != right.measurement().comparator()
                || !Objects.equals(left.measurement().unit(), right.measurement().unit())) {
            return false;
        }
        BigDecimal roundingInterval = left.resolution().add(right.resolution()).divide(new BigDecimal("2"));
        return left.measurement().value().subtract(right.measurement().value()).abs().compareTo(roundingInterval) <= 0;
    }

    private CandidateResult earliest(List<CandidateResult> candidates) {
        return candidates.stream()
                .min(Comparator.comparingInt(CandidateResult::pageNumber)
                        .thenComparingInt(CandidateResult::lineNumber)
                        .thenComparing(CandidateResult::rawLabel))
                .orElseThrow();
    }

    private ReferenceRange resolveReportReference(
            BiomarkerDefinition definition,
            List<CandidateResult> candidates,
            DemographicContext demographics
    ) {
        Map<ReferenceFingerprint, ReferenceRange> distinctValidReferences = new LinkedHashMap<>();
        for (CandidateResult candidate : candidates) {
            ReferenceRange reportReference = candidate.reportReference();
            if (reportReference == null) {
                continue;
            }
            ReferenceResolution resolution = referenceRangeResolver.resolve(definition, reportReference, demographics);
            if (resolution.usedReportReference()) {
                distinctValidReferences.putIfAbsent(ReferenceFingerprint.from(reportReference), reportReference);
            }
        }
        if (distinctValidReferences.size() == 1) {
            return distinctValidReferences.values().iterator().next();
        }
        return null;
    }

    private StructuredBiomarker missing(BiomarkerDefinition definition, boolean conflicted) {
        return new StructuredBiomarker(
                definition.code(),
                definition.displayName(),
                definition.panelType(),
                null,
                null,
                definition.canonicalUnit(),
                null,
                null,
                ReferenceRule.NONE,
                ReferenceSource.NONE,
                null,
                null,
                null,
                definition.order(),
                false,
                conflicted);
    }

    private List<DetectedReportType> orderedDetectedPanels(Set<DetectedReportType> detectedReportTypes) {
        Set<DetectedReportType> requested = detectedReportTypes == null ? Set.of() : detectedReportTypes;
        return List.of(DetectedReportType.values()).stream()
                .filter(requested::contains)
                .collect(Collectors.toUnmodifiableList());
    }

    private record Key(DetectedReportType panelType, String code) {
    }

    private record CandidateResult(
            BiomarkerDefinition definition,
            BiomarkerMeasurement measurement,
            BigDecimal resolution,
            String sourceUnit,
            ReferenceRange reportReference,
            int pageNumber,
            int lineNumber,
            String rawLabel
    ) {
        private CandidateResult {
            Objects.requireNonNull(definition);
            Objects.requireNonNull(measurement);
            rawLabel = rawLabel == null ? "" : rawLabel;
        }
    }

    private record MeasurementFingerprint(
            String value,
            Object valueComparator,
            String unit
    ) {
        static MeasurementFingerprint from(BiomarkerMeasurement measurement) {
            return new MeasurementFingerprint(
                    decimal(measurement.value()),
                    measurement.comparator(),
                    measurement.unit());
        }
    }

    private record ReferenceFingerprint(
            String referenceMin,
            String referenceMax,
            Object referenceRule,
            Object referenceSource
    ) {
        static ReferenceFingerprint from(ReferenceRange referenceRange) {
            return new ReferenceFingerprint(
                    decimal(referenceRange.minimum()),
                    decimal(referenceRange.maximum()),
                    referenceRange.rule(),
                    referenceRange.source());
        }
    }

    private static String decimal(BigDecimal value) {
        return value == null ? null : value.stripTrailingZeros().toPlainString();
    }
}
