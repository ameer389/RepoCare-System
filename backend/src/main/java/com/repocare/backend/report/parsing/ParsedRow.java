package com.repocare.backend.report.parsing;

import com.repocare.backend.report.rules.BiomarkerDefinition;

record ParsedRow(
        NormalizedLine line,
        BiomarkerDefinition definition,
        RawBiomarkerCandidate candidate,
        boolean blocked,
        Source source
) {
    enum Source { STRUCTURED, LEGACY }
}
