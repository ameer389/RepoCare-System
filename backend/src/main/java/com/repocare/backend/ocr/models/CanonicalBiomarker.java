package com.repocare.backend.ocr.models;

import java.util.ArrayList;
import java.util.List;

public class CanonicalBiomarker {
    private String canonicalName;
    private List<String> aliases = new ArrayList<>();
    private List<UnitMapping> unitMappings = new ArrayList<>();
    private List<ReferenceRange> referenceRanges = new ArrayList<>();
    private String category;
    private double confidenceScore;

    public String getCanonicalName() {
        return canonicalName;
    }

    public void setCanonicalName(String canonicalName) {
        this.canonicalName = canonicalName;
    }

    public List<String> getAliases() {
        return aliases;
    }

    public List<UnitMapping> getUnitMappings() {
        return unitMappings;
    }

    public List<ReferenceRange> getReferenceRanges() {
        return referenceRanges;
    }

    public String getCategory() {
        return category;
    }

    public void setCategory(String category) {
        this.category = category;
    }

    public double getConfidenceScore() {
        return confidenceScore;
    }

    public void setConfidenceScore(double confidenceScore) {
        this.confidenceScore = confidenceScore;
    }
}
