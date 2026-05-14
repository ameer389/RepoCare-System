package com.repocare.backend.ai.models;

public class AIInsight {
    private String summary;
    private double confidenceScore;
    private String recommendationSummary;

    public AIInsight(String summary, double confidenceScore) {
        this.summary = summary;
        this.confidenceScore = confidenceScore;
    }

    public String getSummary() {
        return summary;
    }

    public double getConfidenceScore() {
        return confidenceScore;
    }

    public String getRecommendationSummary() {
        return recommendationSummary;
    }

    public void setRecommendationSummary(String recommendationSummary) {
        this.recommendationSummary = recommendationSummary;
    }
}
