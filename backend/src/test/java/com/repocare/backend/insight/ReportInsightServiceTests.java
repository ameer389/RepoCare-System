package com.repocare.backend.insight;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.DetectedReportType;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceRule;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.document.ReportExpectationType;
import com.repocare.backend.firebase.document.ValueComparator;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.insight.dto.AbnormalFindingResponse;
import com.repocare.backend.insight.dto.BiomarkerExplanationResponse;
import com.repocare.backend.insight.dto.ReportInsightResponse;
import com.repocare.backend.insight.knowledge.BiomarkerInsightEntry;
import com.repocare.backend.insight.knowledge.BiomarkerInsightKnowledgeBase;
import com.repocare.backend.insight.knowledge.SharedInsightTexts;
import com.repocare.backend.insight.knowledge.TestKnowledgeBases;
import com.repocare.backend.report.rules.BiomarkerCatalog;
import com.repocare.backend.report.rules.BiomarkerDefinition;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

@ExtendWith(OutputCaptureExtension.class)
class ReportInsightServiceTests {

    private static final AuthenticatedFirebasePrincipal PRINCIPAL =
            new AuthenticatedFirebasePrincipal("uid-123", "user@example.com", "User", true);
    private static final Instant NOW = Instant.parse("2026-10-17T12:30:00Z");
    private static final BiomarkerInsightKnowledgeBase KNOWLEDGE_BASE = new BiomarkerInsightKnowledgeBase();
    private static final SharedInsightTexts SHARED = KNOWLEDGE_BASE.shared();
    private static final BiomarkerCatalog CATALOG = new BiomarkerCatalog();

    private final MedicalReportReadRepository reportRepository = mock(MedicalReportReadRepository.class);
    private final ReportInsightService service =
            new ReportInsightService(reportRepository, KNOWLEDGE_BASE, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void getInsightDoesNotReadAnythingElseWhenReportIsNotOwnedByUid() {
        when(reportRepository.findByUidAndReportId("uid-123", "rep-1")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Medical report not found.");
        verify(reportRepository).findByUidAndReportId("uid-123", "rep-1");
        verifyNoMoreInteractions(reportRepository);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROCESSING", "UNSUPPORTED", "FAILED"})
    void getInsightIsNotAvailableUnlessReportIsCompleted(String status) {
        when(reportRepository.findByUidAndReportId("uid-123", "rep-1"))
                .thenReturn(Optional.of(report(status, biomarker("HGB", "LOW", ReferenceSource.REPORT))));

        assertThatThrownBy(() -> service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Report insight is not available for this report.");
    }

    @Test
    void completedReportWithoutMeasuredValuesIsNotAvailable() {
        stubReport(
                biomarker("HGB", DetectedReportType.CBC, 1, null, null, ReferenceSource.NONE),
                biomarker("RBC", DetectedReportType.CBC, 2, null, null, ReferenceSource.NONE));

        assertThatThrownBy(() -> service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Report insight is not available for this report.");
    }

    @Test
    void getInsightBuildsFromOwnedCompletedReportWithoutWriting() {
        stubReport(
                biomarker("HGB", "LOW", ReferenceSource.REPORT),
                biomarker("WBC", "NORMAL", ReferenceSource.REPORT),
                biomarker("PLT", "HIGH", ReferenceSource.REPORT),
                biomarker("MCV", null, ReferenceSource.REPORT));

        ReportInsightResponse insight = service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH);

        assertThat(insight.insightId()).isEqualTo("insight_rep-1");
        assertThat(insight.reportId()).isEqualTo("rep-1");
        assertThat(insight.language()).isEqualTo("en");
        assertThat(insight.generatedAt()).isEqualTo(NOW);
        assertThat(insight.updatedAt()).isEqualTo(NOW);
        assertThat(insight.knowledgeVersion()).isEqualTo("RC_INSIGHTS_V1");
        assertThat(insight.sourceAttribution()).isEqualTo("Source: MedlinePlus, National Library of Medicine.");
        assertThat(insight.biomarkerExplanations()).extracting(BiomarkerExplanationResponse::code)
                .containsExactly("HGB", "MCV", "WBC", "PLT");
        assertThat(insight.biomarkerExplanations().get(0)).isEqualTo(new BiomarkerExplanationResponse(
                "HGB", "HGB name", "LOW", entry("HGB").about().en(), entry("HGB").low().en()));
        assertThat(insight.abnormalFindings()).containsExactly(
                new AbnormalFindingResponse("HGB", "HGB name", "LOW", entry("HGB").low().en()),
                new AbnormalFindingResponse("PLT", "PLT name", "HIGH", entry("PLT").high().en()));
        assertThat(insight.recommendedFollowUp()).isEqualTo(SHARED.followUp().en());
        assertThat(insight.summary()).isEqualTo("This report has 4 results. 2 are outside their reference ranges: "
                + "HGB name (low), PLT name (high). 1 result could not be compared with a reference range.");
        verify(reportRepository).findByUidAndReportId("uid-123", "rep-1");
        verifyNoMoreInteractions(reportRepository);
    }

    @Test
    void flagMappingForReportRanges() {
        stubReport(
                biomarker("HGB", "LOW", ReferenceSource.REPORT),
                biomarker("WBC", "HIGH", ReferenceSource.REPORT),
                biomarker("PLT", "NORMAL", ReferenceSource.REPORT),
                biomarker("MCV", null, ReferenceSource.REPORT),
                biomarker("MONO_PCT", "LOW", ReferenceSource.REPORT));

        // Display order: HGB, MCV, WBC, PLT, MONO_PCT.
        assertThat(meanings(service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH))).containsExactly(
                entry("HGB").low().en(),
                SHARED.noFlag().en(),
                entry("WBC").high().en(),
                SHARED.normal().en(),
                SHARED.noDirectionText().en());
    }

    @Test
    void unexpectedFlagIsTreatedAsNoComparison() {
        stubReport(biomarker("RBC", "UNEXPECTED", ReferenceSource.REPORT));

        ReportInsightResponse insight = service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH);

        assertThat(insight.biomarkerExplanations().get(0).flag()).isNull();
        assertThat(insight.biomarkerExplanations().get(0).meaning()).isEqualTo(SHARED.noFlag().en());
        assertThat(insight.abnormalFindings()).isEmpty();
    }

    @Test
    void flagMappingForStandardReferenceRanges() {
        stubReport(
                biomarker("HDL_C", "LOW", ReferenceSource.TRUSTED_FALLBACK),
                biomarker("TOTAL_CHOLESTEROL", "NORMAL", ReferenceSource.TRUSTED_FALLBACK),
                biomarker("LDL_C", "LOW", ReferenceSource.TRUSTED_FALLBACK),
                biomarker("NON_HDL_C", null, ReferenceSource.TRUSTED_FALLBACK));

        ReportInsightResponse insight = service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH);

        String note = SHARED.fallbackNote().en() + " ";
        assertThat(meanings(insight)).containsExactly(
                note + SHARED.fallbackNormal().en(),
                note + entry("HDL_C").low().en(),
                note + SHARED.fallbackOutside().en(),
                SHARED.noFlag().en());
        assertThat(insight.abnormalFindings()).extracting(AbnormalFindingResponse::message)
                .containsExactly(note + entry("HDL_C").low().en(), note + SHARED.fallbackOutside().en());
    }

    @Test
    void builtInBandFlagsWithSourceNoneUseStandardRangeWordingNeverPrintedOnYourReport() {
        stubReport(
                biomarker("TOTAL_CHOLESTEROL", "NORMAL", ReferenceSource.NONE),
                biomarker("HDL_C", "LOW", ReferenceSource.NONE),
                biomarker("LDL_C", "HIGH", ReferenceSource.NONE),
                biomarker("NON_HDL_C", null, ReferenceSource.NONE));

        ReportInsightResponse english = service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH);
        ReportInsightResponse arabic = service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ARABIC);

        String note = SHARED.fallbackNote().en() + " ";
        assertThat(meanings(english)).containsExactly(
                note + SHARED.fallbackNormal().en(),
                note + entry("HDL_C").low().en(),
                note + entry("LDL_C").high().en(),
                SHARED.noFlag().en());
        assertThat(meanings(english)).noneMatch(meaning -> meaning.contains("printed on your report"));
        assertThat(meanings(english)).doesNotContain(SHARED.normal().en());
        String arabicNote = SHARED.fallbackNote().ar() + " ";
        assertThat(meanings(arabic)).containsExactly(
                arabicNote + SHARED.fallbackNormal().ar(),
                arabicNote + entry("HDL_C").low().ar(),
                arabicNote + entry("LDL_C").high().ar(),
                SHARED.noFlag().ar());
        assertThat(meanings(arabic)).doesNotContain(SHARED.normal().ar());
    }

    @Test
    void legacyBiomarkerWithoutReferenceSourceKeepsReportRangeWording() {
        stubReport(biomarker("HGB", "NORMAL", null));

        ReportInsightResponse insight = service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH);

        assertThat(meanings(insight)).containsExactly(SHARED.normal().en());
    }

    @Test
    void onlyMeasuredBiomarkersAppearInDisplayOrder() {
        stubReport(
                biomarker("CREATININE", DetectedReportType.KFT, 1, 1.0, "NORMAL", ReferenceSource.REPORT),
                biomarker("WBC", DetectedReportType.CBC, 7, 6.0, "NORMAL", ReferenceSource.REPORT),
                biomarker("RBC", DetectedReportType.CBC, 2, null, null, ReferenceSource.NONE),
                biomarker("HGB", DetectedReportType.CBC, 1, 13.0, "NORMAL", ReferenceSource.REPORT),
                biomarker("ALT", DetectedReportType.LFT, 1, 20.0, "NORMAL", ReferenceSource.REPORT));

        ReportInsightResponse insight = service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH);

        assertThat(insight.biomarkerExplanations()).extracting(BiomarkerExplanationResponse::code)
                .containsExactly("HGB", "WBC", "ALT", "CREATININE");
        assertThat(insight.summary())
                .isEqualTo("This report has 4 results, and all of them are within their reference ranges.");
        assertThat(insight.abnormalFindings()).isEmpty();
        assertThat(insight.recommendedFollowUp()).isNull();
    }

    @Test
    void arabicUsesArabicTextsAndEnglishDisplayNames() {
        stubReport(
                biomarker("HGB", "LOW", ReferenceSource.REPORT),
                biomarker("WBC", "NORMAL", ReferenceSource.REPORT),
                biomarker("CHOL_HDL_RATIO", "HIGH", ReferenceSource.TRUSTED_FALLBACK));

        ReportInsightResponse insight = service.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ARABIC);

        assertThat(insight.language()).isEqualTo("ar");
        assertThat(insight.biomarkerExplanations()).containsExactly(
                new BiomarkerExplanationResponse("HGB", "HGB name", "LOW", entry("HGB").about().ar(), entry("HGB").low().ar()),
                new BiomarkerExplanationResponse("WBC", "WBC name", "NORMAL", entry("WBC").about().ar(), SHARED.normal().ar()),
                new BiomarkerExplanationResponse("CHOL_HDL_RATIO", "CHOL_HDL_RATIO name", "HIGH",
                        entry("CHOL_HDL_RATIO").about().ar(),
                        SHARED.fallbackNote().ar() + " " + entry("CHOL_HDL_RATIO").high().ar()));
        assertThat(insight.recommendedFollowUp()).isEqualTo(SHARED.followUp().ar());
        assertThat(insight.sourceAttribution()).isEqualTo("المصدر: MedlinePlus، المكتبة الوطنية الطبية الأمريكية.");
        assertThat(insight.summary()).isEqualTo(
                "في هذا التقرير 3 نتائج، منها نتيجتان خارج النطاق المرجعي: HGB name (منخفض)، CHOL_HDL_RATIO name (مرتفع).");
    }

    @Test
    void missingKnowledgeBaseEntryIsLeftOutOfExplanationsOnlyAndLoggedWithCodeOnly(CapturedOutput output) {
        ReportInsightService withoutHgb = new ReportInsightService(
                reportRepository, TestKnowledgeBases.withoutEntry("HGB"), Clock.fixed(NOW, ZoneOffset.UTC));
        stubReport(
                biomarker("HGB", "HIGH", ReferenceSource.REPORT),
                biomarker("WBC", "NORMAL", ReferenceSource.REPORT));

        ReportInsightResponse insight = withoutHgb.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH);

        assertThat(insight.biomarkerExplanations()).extracting(BiomarkerExplanationResponse::code).containsExactly("WBC");
        assertThat(insight.abnormalFindings()).containsExactly(
                new AbnormalFindingResponse("HGB", "HGB name", "HIGH", SHARED.noDirectionText().en()));
        assertThat(insight.summary()).startsWith("This report has 2 results. 1 is outside its reference range: HGB name (high).");
        assertThat(output.getAll())
                .contains("Report Insights knowledge base has no entry for biomarker code HGB.")
                .doesNotContain("HGB name")
                .doesNotContain("12.5")
                .doesNotContain(SHARED.noDirectionText().en());
    }

    @Test
    void missingKnowledgeBaseEntryStillFollowsTheReferenceSource() {
        ReportInsightService withoutLdl = new ReportInsightService(
                reportRepository, TestKnowledgeBases.withoutEntry("LDL_C"), Clock.fixed(NOW, ZoneOffset.UTC));
        String note = SHARED.fallbackNote().en() + " ";

        stubReport(biomarker("LDL_C", "HIGH", ReferenceSource.TRUSTED_FALLBACK));
        assertThat(withoutLdl.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH).abnormalFindings())
                .extracting(AbnormalFindingResponse::message).containsExactly(note + SHARED.fallbackOutside().en());

        stubReport(biomarker("LDL_C", "HIGH", ReferenceSource.REPORT));
        assertThat(withoutLdl.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH).abnormalFindings())
                .extracting(AbnormalFindingResponse::message).containsExactly(SHARED.noDirectionText().en());

        stubReport(biomarker("LDL_C", "NORMAL", ReferenceSource.TRUSTED_FALLBACK));
        ReportInsightResponse normal = withoutLdl.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH);
        assertThat(normal.biomarkerExplanations()).isEmpty();
        assertThat(normal.abnormalFindings()).isEmpty();
        assertThat(normal.summary()).isEqualTo("This report has 1 result, and it is within its reference range.");

        stubReport(biomarker("LDL_C", null, ReferenceSource.TRUSTED_FALLBACK));
        assertThat(withoutLdl.getInsight(PRINCIPAL, "rep-1", InsightLanguage.ENGLISH).summary())
                .isEqualTo("This report has 1 result. 1 result could not be compared with a reference range.");
    }

    private void stubReport(BiomarkerDocument... biomarkers) {
        when(reportRepository.findByUidAndReportId("uid-123", "rep-1"))
                .thenReturn(Optional.of(report("COMPLETED", biomarkers)));
    }

    private static List<String> meanings(ReportInsightResponse insight) {
        return insight.biomarkerExplanations().stream().map(BiomarkerExplanationResponse::meaning).toList();
    }

    private static BiomarkerInsightEntry entry(String code) {
        return KNOWLEDGE_BASE.find(code).orElseThrow();
    }

    private static BiomarkerDocument biomarker(String code, String flag, ReferenceSource referenceSource) {
        BiomarkerDefinition definition = CATALOG.all().stream()
                .filter(candidate -> candidate.code().equals(code))
                .findFirst()
                .orElseThrow();
        return biomarker(code, definition.panelType(), definition.order(), 12.5, flag, referenceSource);
    }

    private static BiomarkerDocument biomarker(
            String code,
            DetectedReportType panelType,
            int order,
            Double value,
            String flag,
            ReferenceSource referenceSource
    ) {
        return new BiomarkerDocument(
                code,
                code + " name",
                panelType,
                value,
                value == null ? null : ValueComparator.EQ,
                "unit",
                1.0,
                20.0,
                ReferenceRule.RANGE,
                referenceSource,
                "1 - 20",
                flag,
                order);
    }

    private static MedicalReportDocument report(String status, BiomarkerDocument... biomarkers) {
        return new MedicalReportDocument(
                "doc",
                "uid-123",
                "rep-1",
                "CBC",
                ReportExpectationType.CBC,
                List.of(DetectedReportType.CBC),
                status,
                LocalDate.parse("2026-06-20"),
                Instant.parse("2026-06-20T13:25:11Z"),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                Arrays.asList(biomarkers),
                Instant.parse("2026-06-20T13:25:11Z"),
                Instant.parse("2026-06-20T13:25:11Z"));
    }
}
