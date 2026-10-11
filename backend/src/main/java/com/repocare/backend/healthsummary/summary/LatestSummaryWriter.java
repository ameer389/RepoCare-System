package com.repocare.backend.healthsummary.summary;

import com.repocare.backend.healthsummary.score.HeartHealthScore;
import com.repocare.backend.healthsummary.score.ScoreBasisItem;
import com.repocare.backend.healthsummary.status.AttentionItem;
import com.repocare.backend.healthsummary.status.HealthStatus;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Deterministic {@code latestSummary} wording (shared/domain/health-summary.md, Latest Summary Wording).
 * Sentences: score, status, missing score components. Never contains biomarker values.
 */
public final class LatestSummaryWriter {

    static final int ATTENTION_SENTENCES = 2;

    private static final Map<String, String> PANEL_LABELS = Map.of(
            "CBC", "blood count (CBC)",
            "LFT", "liver function tests (LFT)",
            "KFT", "kidney function tests (KFT)",
            "LIPID_PROFILE", "lipid profile",
            "BLOOD_GLUCOSE", "blood glucose tests");

    private LatestSummaryWriter() {
    }

    public static String write(HeartHealthScore score, HealthStatus status, boolean knownDiabetes) {
        List<String> sentences = new ArrayList<>();
        if (score.healthScore() != null) {
            sentences.add("Your estimated Heart Health Score is " + score.healthScore() + "/100.");
        }
        sentences.addAll(statusSentences(status));
        if (score.healthScore() == null) {
            sentences.addAll(missingComponentSentences(score.scoreBasis(), knownDiabetes));
        }
        return String.join(" ", sentences);
    }

    private static List<String> statusSentences(HealthStatus status) {
        return switch (status.overallStatus()) {
            case GOOD -> List.of("Your recent results are within their provided reference ranges.");
            case INCOMPLETE ->
                    List.of("Not enough recent health data is available yet to generate a complete health summary.");
            case ATTENTION -> attentionSentences(status.attentionItems());
        };
    }

    private static List<String> attentionSentences(List<AttentionItem> items) {
        List<String> sentences = new ArrayList<>();
        items.stream().limit(ATTENTION_SENTENCES).map(LatestSummaryWriter::attentionSentence).forEach(sentences::add);
        int remaining = items.size() - ATTENTION_SENTENCES;
        if (remaining > 0) {
            sentences.add("Results in " + plural(remaining, "more panel", "more panels") + " may need attention.");
        }
        return sentences;
    }

    private static String attentionSentence(AttentionItem item) {
        if (item.type() == AttentionItem.Type.PROFILE_BMI) {
            return "Your BMI may need attention.";
        }
        String label = item.panel() == null ? null : PANEL_LABELS.get(item.panel());
        String where = label == null ? "in a recent report" : "in your " + label;
        return plural(item.count(), "result", "results") + " " + where + " may need attention.";
    }

    /** The "Add …" sentence first, then per-item sentences in scoreBasis order. */
    private static List<String> missingComponentSentences(List<ScoreBasisItem> scoreBasis, boolean knownDiabetes) {
        if (scoreBasis.stream().allMatch(item -> item.reason() == ScoreBasisItem.Reason.MISSING_PROFILE_DATA)) {
            return List.of("Add your age, height, and weight to your profile to calculate your Heart Health Score.");
        }
        if (scoreBasis.stream().anyMatch(item -> item.reason() == ScoreBasisItem.Reason.AGE_NOT_ELIGIBLE)) {
            return List.of("The Heart Health Score is available for adults aged 20 and over.");
        }
        List<String> toAdd = new ArrayList<>();
        List<String> notUsed = new ArrayList<>();
        for (ScoreBasisItem item : scoreBasis) {
            if (item.used()) {
                continue;
            }
            switch (item.reason()) {
                case MISSING_PROFILE_DATA -> toAdd.add("your height and weight to your profile");
                case NO_RECENT_RESULT -> toAdd.add(item.component() == ScoreBasisItem.Component.LIPIDS
                        ? "a recent lipid profile"
                        : knownDiabetes ? "a recent HbA1c result" : "a recent HbA1c or fasting glucose result");
                case BMI_NOT_SCORED -> notUsed.add("The Heart Health Score does not use your current BMI range.");
                case RESULT_NOT_SCORABLE -> notUsed.add(item.component() == ScoreBasisItem.Component.LIPIDS
                        ? "Your latest lipid result can't be used for the Heart Health Score."
                        : "Your latest glucose result can't be used for the Heart Health Score.");
                case AGE_NOT_ELIGIBLE -> throw new IllegalStateException("AGE_NOT_ELIGIBLE is handled above");
            }
        }
        List<String> sentences = new ArrayList<>();
        if (!toAdd.isEmpty()) {
            sentences.add("Add " + joinItems(toAdd) + " to calculate your Heart Health Score.");
        }
        sentences.addAll(notUsed);
        return sentences;
    }

    /** "A", "A and B", "A, B, and C". */
    static String joinItems(List<String> items) {
        if (items.size() <= 2) {
            return String.join(" and ", items);
        }
        return String.join(", ", items.subList(0, items.size() - 1)) + ", and " + items.get(items.size() - 1);
    }

    private static String plural(int count, String singular, String plural) {
        return count + " " + (count == 1 ? singular : plural);
    }
}
