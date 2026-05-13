package com.repocare.backend.dto;

import java.util.List;

public class ReportInsightResponse {
    private String summary;
    private List<String> insights;
    private String medicalDisclaimer;

    public ReportInsightResponse(String summary, List<String> insights, String medicalDisclaimer) {
        this.summary = summary;
        this.insights = insights;
        this.medicalDisclaimer = medicalDisclaimer;
    }

    public String getSummary() {
        return summary;
    }

    public List<String> getInsights() {
        return insights;
    }

    public String getMedicalDisclaimer() {
        return medicalDisclaimer;
    }
}

