package com.repocare.backend.ocr.models;

public class UnitMapping {
    private String sourceUnit;
    private String canonicalUnit;
    private double conversionFactor;

    public String getSourceUnit() {
        return sourceUnit;
    }

    public void setSourceUnit(String sourceUnit) {
        this.sourceUnit = sourceUnit;
    }

    public String getCanonicalUnit() {
        return canonicalUnit;
    }

    public void setCanonicalUnit(String canonicalUnit) {
        this.canonicalUnit = canonicalUnit;
    }

    public double getConversionFactor() {
        return conversionFactor;
    }

    public void setConversionFactor(double conversionFactor) {
        this.conversionFactor = conversionFactor;
    }
}
