package com.repocare.backend.meal.notes;

import com.repocare.backend.ai.chat.ChatBiomarkerLexicon;
import com.repocare.backend.ai.meal.FoodCategory;
import com.repocare.backend.firebase.document.BiomarkerDocument;
import com.repocare.backend.firebase.document.MedicalReportDocument;
import com.repocare.backend.firebase.document.ReferenceSource;
import com.repocare.backend.firebase.repository.MedicalReportReadRepository;
import com.repocare.backend.healthsummary.evidence.EvidenceReport;
import com.repocare.backend.healthsummary.evidence.EvidenceReports;
import com.repocare.backend.common.time.RepoCareTime;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Decides a meal's notes when it is analyzed (shared/domain/meal-notes.md). Reads the user's reports through the
 * existing UID-scoped report read and uses the newest value per table biomarker among the
 * {@link #MAX_REPORTS_SEARCHED} newest COMPLETED reports inside the Health Summary 24-month evidence window
 * ({@link EvidenceReports#inWindow}), in evidence order; 20 is the bound AI Chat uses for "my X". Band and sensor
 * readings are never read. A meal with no table category needs no report read.
 */
@Service
public class MealNotesService {

    public static final int MAX_REPORTS_SEARCHED = 20;

    private final MedicalReportReadRepository reports;
    private final Clock clock;

    @Autowired
    public MealNotesService(MedicalReportReadRepository reports) {
        this(reports, Clock.systemUTC());
    }

    public MealNotesService(MedicalReportReadRepository reports, Clock clock) {
        this.reports = reports;
        this.clock = clock;
    }

    /** The notes for these categories. Exceptions from the report read propagate; the caller decides what to store. */
    public List<StoredMealNote> notesFor(String uid, Collection<FoodCategory> categories) {
        if (categories == null || categories.stream().noneMatch(MealNotesTable.CATEGORIES::contains)) {
            return List.of();
        }
        return MealNotesEvaluator.evaluate(categories, newestResults(uid));
    }

    /** Newest value per table biomarker (flag may be NORMAL or null). Older flagged values never replace a newer one. */
    Map<String, NewestResult> newestResults(String uid) {
        LocalDate today = RepoCareTime.today(clock);
        List<MedicalReportDocument> completed = reports.findByUidOrderByUploadedAtDesc(uid).stream()
                .filter(report -> uid.equals(report.uid()))
                .filter(report -> EvidenceReports.COMPLETED.equals(report.status()))
                .filter(report -> report.reportId() != null && !report.reportId().isBlank())
                // A report older than the evidence window (or without an effective date) never supports a note.
                .filter(report -> EvidenceReports.inWindow(evidence(report), today))
                .sorted(Comparator.comparing(MealNotesService::evidence, EvidenceReports.ORDER))
                .limit(MAX_REPORTS_SEARCHED)
                .toList();
        Map<String, NewestResult> newest = new LinkedHashMap<>();
        for (MedicalReportDocument report : completed) {
            LocalDate date = EvidenceReports.effectiveDate(evidence(report));
            for (BiomarkerDocument biomarker : report.biomarkers()) {
                if (biomarker == null || biomarker.value() == null) {
                    continue;
                }
                String code = ChatBiomarkerLexicon.storedCode(biomarker.code());
                if (MealNotesTable.BIOMARKER_CODES.contains(code) && !newest.containsKey(code)) {
                    newest.put(code, new NewestResult(code, biomarker.flag(), report.reportId(), date,
                            standardRange(biomarker)));
                }
            }
            if (newest.size() == MealNotesTable.BIOMARKER_CODES.size()) {
                break;
            }
        }
        return newest;
    }

    /** A flag from a trusted fallback range or a built-in band (referenceSource NONE) uses the standard-range wording. */
    private static boolean standardRange(BiomarkerDocument biomarker) {
        return biomarker.referenceSource() == ReferenceSource.TRUSTED_FALLBACK
                || biomarker.referenceSource() == ReferenceSource.NONE;
    }

    private static EvidenceReport evidence(MedicalReportDocument report) {
        return new EvidenceReport(report.reportId(), report.status(), report.reportDate(), report.uploadedAt(),
                report.processedAt(), List.of());
    }
}
