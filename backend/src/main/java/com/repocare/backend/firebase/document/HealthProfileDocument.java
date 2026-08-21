package com.repocare.backend.firebase.document;

import java.time.Instant;
import java.util.List;

public class HealthProfileDocument {

    private String uid;
    private Integer age;
    private String gender;
    private Double heightCm;
    private Double weightKg;
    private List<String> chronicConditions;
    private List<String> healthGoals;
    private List<String> allergies;
    private List<String> medications;
    private Instant updatedAt;

    public HealthProfileDocument() {
    }

    public HealthProfileDocument(
            String uid,
            Integer age,
            String gender,
            Double heightCm,
            Double weightKg,
            List<String> chronicConditions,
            List<String> healthGoals,
            List<String> allergies,
            List<String> medications,
            Instant updatedAt) {
        this.uid = uid;
        this.age = age;
        this.gender = gender;
        this.heightCm = heightCm;
        this.weightKg = weightKg;
        this.chronicConditions = chronicConditions;
        this.healthGoals = healthGoals;
        this.allergies = allergies;
        this.medications = medications;
        this.updatedAt = updatedAt;
    }

    public String getUid() {
        return uid;
    }

    public void setUid(String uid) {
        this.uid = uid;
    }

    public Integer getAge() {
        return age;
    }

    public void setAge(Integer age) {
        this.age = age;
    }

    public String getGender() {
        return gender;
    }

    public void setGender(String gender) {
        this.gender = gender;
    }

    public Double getHeightCm() {
        return heightCm;
    }

    public void setHeightCm(Double heightCm) {
        this.heightCm = heightCm;
    }

    public Double getWeightKg() {
        return weightKg;
    }

    public void setWeightKg(Double weightKg) {
        this.weightKg = weightKg;
    }

    public List<String> getChronicConditions() {
        return chronicConditions;
    }

    public void setChronicConditions(List<String> chronicConditions) {
        this.chronicConditions = chronicConditions;
    }

    public List<String> getHealthGoals() {
        return healthGoals;
    }

    public void setHealthGoals(List<String> healthGoals) {
        this.healthGoals = healthGoals;
    }

    public List<String> getAllergies() {
        return allergies;
    }

    public void setAllergies(List<String> allergies) {
        this.allergies = allergies;
    }

    public List<String> getMedications() {
        return medications;
    }

    public void setMedications(List<String> medications) {
        this.medications = medications;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }
}
