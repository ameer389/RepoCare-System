package com.repocare.backend.report.parsing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.DetectedReportType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PanelParserRegistryTests {

    @Test
    void runsOnlyDetectedParsersAndCombinesRawCandidatesWithoutCompletion() {
        RecordingParser cbc = new RecordingParser(DetectedReportType.CBC);
        RecordingParser lft = new RecordingParser(DetectedReportType.LFT);
        RecordingParser kft = new RecordingParser(DetectedReportType.KFT);
        PanelParserRegistry registry = new PanelParserRegistry(List.of(cbc, lft, kft));

        List<RawBiomarkerCandidate> candidates = registry.parseDetectedPanels(
                new NormalizedDocument(List.of(), List.of()),
                new PanelDetectionResult(Set.of(DetectedReportType.CBC, DetectedReportType.KFT), Map.of()));

        assertThat(cbc.calls).isEqualTo(1);
        assertThat(lft.calls).isZero();
        assertThat(kft.calls).isEqualTo(1);
        assertThat(candidates).extracting(RawBiomarkerCandidate::candidatePanelType)
                .containsExactly(DetectedReportType.CBC, DetectedReportType.KFT);
    }

    @Test
    void emptyDetectionProducesNoCandidates() {
        RecordingParser cbc = new RecordingParser(DetectedReportType.CBC);
        PanelParserRegistry registry = new PanelParserRegistry(List.of(cbc));

        assertThat(registry.parseDetectedPanels(new NormalizedDocument(List.of(), List.of()),
                new PanelDetectionResult(Set.of(), Map.of()))).isEmpty();
        assertThat(cbc.calls).isZero();
    }

    @Test
    void missingDetectedParserThrowsBeforeReturningPartialCandidates() {
        RecordingParser cbc = new RecordingParser(DetectedReportType.CBC);
        PanelParserRegistry registry = new PanelParserRegistry(List.of(cbc));

        assertThatThrownBy(() -> registry.parseDetectedPanels(new NormalizedDocument(List.of(), List.of()),
                new PanelDetectionResult(Set.of(DetectedReportType.CBC, DetectedReportType.LFT), Map.of())))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LFT");
        assertThat(cbc.calls).isZero();
    }

    @Test
    void defaultRegistryContainsExactlyFiveSupportedParsersAndNoMixedParser() {
        NormalizedDocument document = new NormalizedDocument(List.of(), List.of());

        List<RawBiomarkerCandidate> candidates = PanelParserRegistry.v1Default().parseDetectedPanels(
                document,
                new PanelDetectionResult(Set.of(DetectedReportType.CBC, DetectedReportType.LFT,
                        DetectedReportType.KFT, DetectedReportType.LIPID_PROFILE,
                        DetectedReportType.BLOOD_GLUCOSE), Map.of()));

        assertThat(candidates).isEmpty();
        assertThat(DetectedReportType.values()).hasSize(5);
    }

    private static final class RecordingParser implements PanelParser {
        private final DetectedReportType panelType;
        private int calls;

        private RecordingParser(DetectedReportType panelType) {
            this.panelType = panelType;
        }

        @Override
        public DetectedReportType panelType() {
            return panelType;
        }

        @Override
        public List<RawBiomarkerCandidate> parse(NormalizedDocument document, PanelDetectionResult detectionResult) {
            calls++;
            List<RawBiomarkerCandidate> candidates = new ArrayList<>();
            candidates.add(new RawBiomarkerCandidate(panelType, "raw", "1", null, "", "", "",
                    1, 1, "raw 1"));
            return candidates;
        }
    }
}
