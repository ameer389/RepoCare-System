package com.repocare.backend.insight;

import com.repocare.backend.common.exception.ResourceNotFoundException;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.insight.dto.AbnormalFindingResponse;
import com.repocare.backend.insight.dto.BiomarkerExplanationResponse;
import com.repocare.backend.insight.dto.ReportInsightResponse;
import com.repocare.backend.insight.knowledge.BiomarkerInsightEntry;
import com.repocare.backend.insight.knowledge.BiomarkerInsightKnowledgeBase;
import com.repocare.backend.insight.knowledge.LocalizedText;
import com.repocare.backend.insight.knowledge.SharedInsightTexts;
import com.repocare.backend.report.BiomarkerDisplayOrder;
import com.repocare.backend.security.AuthenticatedFirebasePrincipal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Builds the report insight on each read from the owned COMPLETED report and the knowledge base
 * (shared/domain/report-insights.md). No AI call and no Firestore write.
 */
@Service
public class ReportInsightService {

    private static final Logger LOGGER = LoggerFactory.getLogger(ReportInsightService.class);
    private static final String COMPLETED = "COMPLETED";
    private static final String LOW = "LOW";
    private static final String HIGH = "HIGH";
    private static final String NORMAL = "NORMAL";

    private final MedicalReportReadRepository medicalReportReadRepository;
    private final BiomarkerInsightKnowledgeBase knowledgeBase;
    private final Clock clock;

    @Autowired
    public ReportInsightService(
            MedicalReportReadRepository medicalReportReadRepository,
            BiomarkerInsightKnowledgeBase knowledgeBase
    ) {
        this(medicalReportReadRepository, knowledgeBase, Clock.systemUTC());
    }

    ReportInsightService(
            MedicalReportReadRepository medicalReportReadRepository,
            BiomarkerInsightKnowledgeBase knowledgeBase,
            Clock clock
    ) {
        this.medicalReportReadRepository = medicalReportReadRepository;
        this.knowledgeBase = knowledgeBase;
        this.clock = clock;
    }

    public ReportInsightResponse getInsight(
            AuthenticatedFirebasePrincipal principal,
            String reportId,
            InsightLanguage language
    ) {
        MedicalReportDocument report = medicalReportReadRepository.findByUidAndReportId(principal.uid(), reportId)
                .orElseThrow(() -> new ResourceNotFoundException("Medical report not found."));
        List<BiomarkerDocument> measuredBiomarkers = report.biomarkers().stream()
                .filter(biomarker -> biomarker.value() != null)
                .sorted(BiomarkerDisplayOrder.COMPARATOR)
                .toList();
        if (!COMPLETED.equals(report.status()) || measuredBiomarkers.isEmpty()) {
            throw new ResourceNotFoundException("Report insight is not available for this report.");
        }

        SharedInsightTexts shared = knowledgeBase.shared();
        List<BiomarkerExplanationResponse> explanations = new ArrayList<>();
        List<AbnormalFindingResponse> abnormalFindings = new ArrayList<>();
        List<ReportInsightSummaryWriter.AbnormalResult> abnormalResults = new ArrayList<>();
        int measured = 0;
        int normal = 0;
        int noComparison = 0;
        for (BiomarkerDocument biomarker : measuredBiomarkers) {
            measured++;
            String flag = publicFlag(biomarker.flag());
            BiomarkerInsightEntry entry = knowledgeBase.find(biomarker.code()).orElse(null);
            if (entry == null) {
                LOGGER.warn("Report Insights knowledge base has no entry for biomarker code {}.", biomarker.code());
            }
            String meaning = meaning(language, flag, biomarker.referenceSource(), entry, shared);
            if (entry != null) {
                explanations.add(new BiomarkerExplanationResponse(
                        biomarker.code(), biomarker.displayName(), flag, language.text(entry.about()), meaning));
            }
            if (flag == null) {
                noComparison++;
            } else if (NORMAL.equals(flag)) {
                normal++;
            } else {
                abnormalFindings.add(new AbnormalFindingResponse(biomarker.code(), biomarker.displayName(), flag, meaning));
                abnormalResults.add(new ReportInsightSummaryWriter.AbnormalResult(biomarker.displayName(), HIGH.equals(flag)));
            }
        }

        String summary = ReportInsightSummaryWriter.summary(language,
                new ReportInsightSummaryWriter.Counts(measured, normal, noComparison, abnormalResults));
        Instant generatedAt = clock.instant();
        return new ReportInsightResponse(
                "insight_" + reportId,
                reportId,
                language.code(),
                summary,
                explanations,
                abnormalFindings,
                abnormalFindings.isEmpty() ? null : language.text(shared.followUp()),
                language.text(shared.sourceAttribution()),
                knowledgeBase.version(),
                generatedAt,
                generatedAt);
    }

    /** Flag-to-text mapping; a missing entry behaves as if both directions had no text. */
    private String meaning(
            InsightLanguage language,
            String flag,
            ReferenceSource referenceSource,
            BiomarkerInsightEntry entry,
            SharedInsightTexts shared
    ) {
        if (flag == null) {
            return language.text(shared.noFlag());
        }
        // A flag with source NONE came from a built-in categorical band (shared/domain/medical-reports.md), i.e. a
        // standard range RepoCare uses, never a range printed on the report.
        boolean standardRange = referenceSource == ReferenceSource.TRUSTED_FALLBACK
                || referenceSource == ReferenceSource.NONE;
        LocalizedText text = switch (flag) {
            case LOW -> directionText(entry == null ? null : entry.low(), standardRange, shared);
            case HIGH -> directionText(entry == null ? null : entry.high(), standardRange, shared);
            default -> standardRange ? shared.fallbackNormal() : shared.normal();
        };
        return standardRange
                ? language.text(shared.fallbackNote()) + " " + language.text(text)
                : language.text(text);
    }

    private LocalizedText directionText(LocalizedText text, boolean standardRange, SharedInsightTexts shared) {
        if (text != null) {
            return text;
        }
        return standardRange ? shared.fallbackOutside() : shared.noDirectionText();
    }

    private String publicFlag(String flag) {
        return LOW.equals(flag) || HIGH.equals(flag) || NORMAL.equals(flag) ? flag : null;
    }
}
