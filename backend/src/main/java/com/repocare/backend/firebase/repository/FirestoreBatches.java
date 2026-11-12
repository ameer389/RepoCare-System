package com.repocare.backend.firebase.repository;

import static com.repocare.backend.firebase.repository.FirestoreValues.await;

import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.WriteBatch;
import java.util.List;
import java.util.function.Consumer;

/**
 * Commits write operations in batches. Callers choose the batch size so a batch stays under Firestore's 500-operation
 * and 10 MiB request limits (large sample buckets use small batches).
 */
final class FirestoreBatches {

    private FirestoreBatches() {
    }

    static void commit(Firestore firestore, List<Consumer<WriteBatch>> operations, int batchSize, String failureMessage) {
        for (int start = 0; start < operations.size(); start += batchSize) {
            WriteBatch batch = firestore.batch();
            operations.subList(start, Math.min(start + batchSize, operations.size())).forEach(op -> op.accept(batch));
            await(batch.commit(), failureMessage);
        }
    }

    /** Deletes up to {@code limit} documents owned by {@code uid} from {@code source}; returns how many were deleted. */
    static int deleteBySource(Firestore firestore, CollectionReference collection, String uid, String source, int limit,
            String failureMessage) {
        List<QueryDocumentSnapshot> documents = await(collection.whereEqualTo("uid", uid)
                .whereEqualTo("source", source)
                .limit(limit)
                .get(), failureMessage).getDocuments();
        if (documents.isEmpty()) {
            return 0;
        }
        commit(firestore, documents.stream()
                .<Consumer<WriteBatch>>map(document -> batch -> batch.delete(document.getReference()))
                .toList(), 400, failureMessage);
        return documents.size();
    }
}
