package com.repocare.backend.firebase.repository;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.google.api.core.ApiFutures;
import com.google.cloud.firestore.CollectionReference;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Mockito-backed Firestore stand-in for read-path tests: document gets, batched getAll, and equality queries with an
 * optional limit, evaluated against stored maps. Queries return documents in document ID order (Firestore's default
 * order without orderBy). Counts billed reads: one per document get or getAll entry, and one per returned query
 * document with a minimum of one per query. Also records the shape of each operation.
 */
final class FakeFirestore {

    final Firestore firestore = mock(Firestore.class);
    private final Map<String, TreeMap<String, Map<String, Object>>> data = new LinkedHashMap<>();
    private final Map<String, CollectionReference> collections = new LinkedHashMap<>();
    private final Map<DocumentReference, String[]> references = new IdentityHashMap<>();
    final List<String> operations = new ArrayList<>();
    int billedReads;

    FakeFirestore() {
        when(firestore.collection(anyString())).thenAnswer(call -> collection(call.getArgument(0)));
        doAnswer(call -> {
            List<DocumentSnapshot> snapshots = new ArrayList<>();
            for (Object argument : call.getArguments()) {
                if (argument instanceof DocumentReference[] array) {
                    for (DocumentReference reference : array) snapshots.add(read(reference));
                } else if (argument instanceof DocumentReference reference) {
                    snapshots.add(read(reference));
                }
            }
            operations.add("getAll:" + snapshots.size());
            billedReads += snapshots.size();
            return ApiFutures.immediateFuture(snapshots);
        }).when(firestore).getAll(any(DocumentReference[].class));
    }

    FakeFirestore put(String collection, String documentId, Map<String, Object> fields) {
        data.computeIfAbsent(collection, ignored -> new TreeMap<>()).put(documentId, new LinkedHashMap<>(fields));
        return this;
    }

    void resetCounters() {
        operations.clear();
        billedReads = 0;
    }

    private CollectionReference collection(String name) {
        return collections.computeIfAbsent(name, ignored -> {
            CollectionReference collection = mock(CollectionReference.class);
            when(collection.document(anyString())).thenAnswer(call -> reference(name, call.getArgument(0)));
            when(collection.whereEqualTo(anyString(), any())).thenAnswer(call ->
                    query(name, List.<Object[]>of(new Object[] {call.getArgument(0), call.getArgument(1)}), null, null));
            return collection;
        });
    }

    private DocumentReference reference(String collection, String id) {
        DocumentReference reference = mock(DocumentReference.class);
        references.put(reference, new String[] {collection, id});
        when(reference.getId()).thenReturn(id);
        when(reference.get()).thenAnswer(call -> {
            operations.add("get:" + collection);
            billedReads++;
            return ApiFutures.immediateFuture(read(reference));
        });
        return reference;
    }

    private DocumentSnapshot read(DocumentReference reference) {
        String[] path = references.get(reference);
        Map<String, Object> fields = data.getOrDefault(path[0], new TreeMap<>()).get(path[1]);
        return snapshot(path[1], fields);
    }

    private Query query(String collection, List<Object[]> filters, Integer limit, List<String> projection) {
        Query query = mock(Query.class);
        when(query.whereEqualTo(anyString(), any())).thenAnswer(call -> {
            List<Object[]> next = new ArrayList<>(filters);
            next.add(new Object[] {call.getArgument(0), call.getArgument(1)});
            return query(collection, next, limit, projection);
        });
        when(query.limit(anyInt())).thenAnswer(call -> query(collection, filters, call.getArgument(0), projection));
        when(query.select(any(String[].class))).thenAnswer(call -> {
            List<String> fields = new ArrayList<>();
            for (Object argument : call.getArguments()) {
                if (argument instanceof String[] array) fields.addAll(List.of(array));
                else if (argument instanceof String field) fields.add(field);
            }
            return query(collection, filters, limit, fields);
        });
        when(query.get()).thenAnswer(call -> {
            List<QueryDocumentSnapshot> matches = new ArrayList<>();
            data.getOrDefault(collection, new TreeMap<>()).forEach((id, fields) -> {
                boolean matched = filters.stream().allMatch(filter -> Objects.equals(fields.get((String) filter[0]), filter[1]));
                if (matched && (limit == null || matches.size() < limit)) matches.add(snapshot(id, project(fields, projection)));
            });
            StringBuilder shape = new StringBuilder("query:" + collection);
            filters.forEach(filter -> shape.append(':').append(filter[0]));
            if (limit != null) shape.append(":limit=").append(limit);
            if (projection != null) shape.append(":select");
            operations.add(shape.toString());
            billedReads += Math.max(1, matches.size());
            QuerySnapshot snapshot = mock(QuerySnapshot.class);
            when(snapshot.getDocuments()).thenReturn(matches);
            when(snapshot.isEmpty()).thenReturn(matches.isEmpty());
            return ApiFutures.immediateFuture(snapshot);
        });
        return query;
    }

    /** A projected query returns only the selected fields (Firestore omits the others from the snapshot). */
    private static Map<String, Object> project(Map<String, Object> fields, List<String> projection) {
        if (projection == null) return fields;
        Map<String, Object> projected = new LinkedHashMap<>();
        fields.forEach((key, value) -> {
            if (projection.contains(key)) projected.put(key, value);
        });
        return projected;
    }

    private static QueryDocumentSnapshot snapshot(String id, Map<String, Object> fields) {
        QueryDocumentSnapshot snapshot = mock(QueryDocumentSnapshot.class);
        when(snapshot.getId()).thenReturn(id);
        when(snapshot.exists()).thenReturn(fields != null);
        when(snapshot.getData()).thenAnswer(call -> fields == null ? null : new LinkedHashMap<>(fields));
        when(snapshot.get(anyString())).thenAnswer(call -> fields == null ? null : fields.get((String) call.getArgument(0)));
        return snapshot;
    }
}
