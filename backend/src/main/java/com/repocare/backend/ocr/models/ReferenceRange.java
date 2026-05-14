package com.repocare.backend.ocr.models;

public class ReferenceRange {
    private double minValue;
    private double maxValue;
    private String unit;
    private String populationContext;

    public double getMinValue() {
        return minValue;
    }

    public void setMinValue(double minValue) {
        this.minValue = minValue;
    }

    public double getMaxValue() {
        return maxValue;
    }

    public void setMaxValue(double maxValue) {
        this.maxValue = maxValue;
    }

    public String getUnit() {
        return unit;
    }

    public void setUnit(String unit) {
        this.unit = unit;
    }

    public String getPopulationContext() {
        return populationContext;
    }

    public void setPopulationContext(String populationContext) {
        this.populationContext = populationContext;
    }
}
