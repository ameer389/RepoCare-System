package com.repocare.backend.firebase.repository;

import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Transaction;
import com.repocare.backend.firebase.document.EncryptedValue;
import java.util.Objects;

/**
 * Proof that a synchronization worker may still write glucose data for a provider connection, checked INSIDE each
 * write transaction. The write commits only if, at commit time, the connection is {@code CONNECTED}, {@code lease}
 * (owner and fencing token) is still held and unexpired, AND the stored sealed session is exactly {@code session}.
 *
 * <p>The session check closes a gap the lease alone leaves: after a disconnect followed by a reconnect with new
 * credentials, a worker from the old connection can never write into, or advance the checkpoints of, the new one.
 *
 * @param session the encrypted session the worker started with
 */
public record GlucoseWriteFence(ProviderSyncLease.Guard lease, EncryptedValue session) {

    public GlucoseWriteFence {
        Objects.requireNonNull(lease, "lease");
        Objects.requireNonNull(session, "session");
    }

    /** Reads the connection inside {@code transaction}; throws if the fence no longer holds (nothing is written). */
    void verify(Firestore firestore, Transaction transaction, String uid) throws Exception {
        DocumentSnapshot connection = transaction.get(
                FirestoreProviderConnectionRepository.connectionReference(firestore, uid, lease.provider())).get();
        if (!FirestoreProviderConnectionRepository.leaseValid(connection, uid, lease)
                || !session.equals(FirestoreValues.toEncrypted(connection.get("encryptedSession")))) {
            throw new ProviderSyncLease.LeaseNotHeldException();
        }
    }

    /** The cause chain of a failed transaction contains a rejected fence. */
    static ProviderSyncLease.LeaseNotHeldException rejection(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof ProviderSyncLease.LeaseNotHeldException rejected) {
                return rejected;
            }
        }
        return null;
    }
}
