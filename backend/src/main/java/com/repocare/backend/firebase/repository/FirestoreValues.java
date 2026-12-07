package com.repocare.backend.firebase.repository;

import com.google.api.core.ApiFuture;
import com.google.cloud.Timestamp;
import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.FirestoreTimeoutException;
import com.repocare.backend.firebase.document.EncryptedValue;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Value conversions shared by the provider-integration and health-data repositories.
 */
final class FirestoreValues {

    private FirestoreValues() {
    }

    static Timestamp timestamp(Instant instant) {
        return instant == null ? null : Timestamp.ofTimeSecondsAndNanos(instant.getEpochSecond(), instant.getNano());
    }

    static Long toLong(Object value) {
        if (value instanceof Number number) {
            return number.longValue();
        }
        return null;
    }

    static boolean toBoolean(Object value) {
        return value instanceof Boolean bool && bool;
    }

    static List<String> toStringList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<String> result = new ArrayList<>();
        for (Object item : list) {
            if (item instanceof String text) {
                result.add(text);
            }
        }
        return result;
    }

    static List<Double> toDoubleList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<Double> result = new ArrayList<>(list.size());
        for (Object item : list) {
            result.add(item instanceof Number number ? number.doubleValue() : null);
        }
        return result;
    }

    static List<Long> toLongList(Object value) {
        if (!(value instanceof List<?> list)) {
            return List.of();
        }
        List<Long> result = new ArrayList<>(list.size());
        for (Object item : list) {
            result.add(item instanceof Number number ? number.longValue() : null);
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> toMap(Object value) {
        if (value instanceof Map<?, ?> map) {
            return (Map<String, Object>) map;
        }
        return Map.of();
    }

    static Map<String, Double> toDoubleMap(Object value) {
        Map<String, Double> result = new LinkedHashMap<>();
        toMap(value).forEach((key, item) -> {
            if (item instanceof Number number) {
                result.put(key, number.doubleValue());
            }
        });
        return result;
    }

    static Map<String, String> toStringMap(Object value) {
        Map<String, String> result = new LinkedHashMap<>();
        toMap(value).forEach((key, item) -> {
            if (item instanceof String text) {
                result.put(key, text);
            }
        });
        return result;
    }

    static Map<String, Object> encrypted(EncryptedValue value) {
        if (value == null) {
            return null;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("keyId", value.keyId());
        data.put("iv", value.iv());
        data.put("ciphertext", value.ciphertext());
        return data;
    }

    static EncryptedValue toEncrypted(Object value) {
        Map<String, Object> data = toMap(value);
        Object keyId = data.get("keyId");
        Object iv = data.get("iv");
        Object ciphertext = data.get("ciphertext");
        if (keyId instanceof String k && iv instanceof String i && ciphertext instanceof String c) {
            return new EncryptedValue(k, i, c);
        }
        return null;
    }

    /**
     * {@link #await(ApiFuture, String)} with a deadline: a stalled call fails after {@code timeout} instead of blocking
     * forever. The operation may still complete remotely after the local timeout, so callers must only use this for
     * idempotent or compare-and-set operations that are safe to retry.
     */
    static <T> T await(ApiFuture<T> future, java.time.Duration timeout, String failureMessage) {
        try {
            return future.get(timeout.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (java.util.concurrent.TimeoutException exception) {
            future.cancel(true);
            throw new FirestoreTimeoutException("Timed out: " + failureMessage, exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted: " + failureMessage, exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException(failureMessage, exception);
        }
    }

    static <T> T await(ApiFuture<T> future, String failureMessage) {
        try {
            return future.get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new FirestorePersistenceException("Interrupted: " + failureMessage, exception);
        } catch (ExecutionException exception) {
            throw new FirestorePersistenceException(failureMessage, exception);
        }
    }
}
