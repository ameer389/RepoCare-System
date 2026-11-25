package com.repocare.backend.firebase.repository;

import com.repocare.backend.firebase.document.HealthAlertDocument;

/**
 * Outcome of an atomic alert status update. The caller's transition decides {@code REJECTED}, {@code UNCHANGED} or
 * {@code UPDATED} from the alert read inside the transaction; {@code NOT_FOUND} means the alert no longer exists for
 * that user. {@code alert} is the stored state after the update (null for NOT_FOUND).
 */
public record AlertStatusUpdate(Result result, HealthAlertDocument alert) {

    public enum Result {
        NOT_FOUND,
        REJECTED,
        UNCHANGED,
        UPDATED
    }

    public static AlertStatusUpdate notFound() {
        return new AlertStatusUpdate(Result.NOT_FOUND, null);
    }

    public static AlertStatusUpdate rejected(HealthAlertDocument current) {
        return new AlertStatusUpdate(Result.REJECTED, current);
    }

    public static AlertStatusUpdate unchanged(HealthAlertDocument current) {
        return new AlertStatusUpdate(Result.UNCHANGED, current);
    }

    public static AlertStatusUpdate updated(HealthAlertDocument updated) {
        return new AlertStatusUpdate(Result.UPDATED, updated);
    }
}
