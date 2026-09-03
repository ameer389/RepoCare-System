package com.repocare.backend.report.structured;

import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.report.rules.InterpretationCategory;
import java.math.BigDecimal;

public record StructuredBiomarker(
        String code,
        String displayName,
        DetectedReportType panelType,
        BigDecimal value,
        ValueComparator valueComparator,
        String unit,
        BigDecimal referenceMin,
        BigDecimal referenceMax,
        ReferenceRule referenceRule,
        ReferenceSource referenceSource,
        String referenceRangeRaw,
        String flag,
        InterpretationCategory interpretationCategory,
        Integer order,
        boolean usable,
        boolean conflicted
) {
}
