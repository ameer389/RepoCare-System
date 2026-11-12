package com.repocare.backend.sensor.googlehealth;

import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument.DataDeletionState;
import com.repocare.backend.firebase.repository.DailyMetricRepository;
import com.repocare.backend.firebase.repository.HealthSampleRepository;
import com.repocare.backend.firebase.repository.HealthSessionRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.sensor.googlehealth.dto.GoogleHealthStatusResponse.DataDeletionResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.IntSupplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Deletes RepoCare's stored copy of a user's Google Health data (design G15). Independent of disconnect: it works
 * while connected or after disconnecting, never touches data at Google, and never runs automatically.
 *
 * <p>Deletion runs in batches within the sync time budget. If it cannot finish in one request it reports
 * {@code RUNNING}; calling again continues (the operation is idempotent).
 */
public class GoogleHealthDataDeletionService {

    private static final Logger LOGGER = LoggerFactory.getLogger(GoogleHealthDataDeletionService.class);
    static final String PROVIDER = GoogleHealthScopes.PROVIDER;
    private static final int BATCH_LIMIT = 300;

    private final GoogleHealthProperties properties;
    private final ProviderConnectionRepository connectionRepository;
    private final HealthSampleRepository sampleRepository;
    private final DailyMetricRepository dailyRepository;
    private final HealthSessionRepository sessionRepository;
    private final GoogleHealthLatestReadingsWriter latestReadingsWriter;
    private final Clock clock;

    public GoogleHealthDataDeletionService(
            GoogleHealthProperties properties,
            ProviderConnectionRepository connectionRepository,
            HealthSampleRepository sampleRepository,
            DailyMetricRepository dailyRepository,
            HealthSessionRepository sessionRepository,
            GoogleHealthLatestReadingsWriter latestReadingsWriter,
            Clock clock
    ) {
        this.properties = properties;
        this.connectionRepository = connectionRepository;
        this.sampleRepository = sampleRepository;
        this.dailyRepository = dailyRepository;
        this.sessionRepository = sessionRepository;
        this.latestReadingsWriter = latestReadingsWriter;
        this.clock = clock;
    }

    public DataDeletionResponse deleteStoredData(String uid) {
        Instant start = clock.instant();
        String leaseOwner = "delete-" + UUID.randomUUID();
        if (!connectionRepository.acquireLease(uid, PROVIDER, leaseOwner, start,
                start.plus(GoogleHealthSyncService.LEASE_DURATION))) {
            throw new GoogleHealthConflictException("A Google Health sync is running. Try again shortly.",
                    "SYNC_IN_PROGRESS");
        }
        try {
            DataDeletionState previous = connectionRepository.find(uid, PROVIDER)
                    .map(ProviderConnectionDocument::dataDeletion)
                    .orElse(null);
            boolean continuing = previous != null && "RUNNING".equals(previous.status());
            Instant requestedAt = continuing ? previous.requestedAt() : start;
            long deleted = continuing && previous.deletedDocuments() != null ? previous.deletedDocuments() : 0;
            connectionRepository.updateDataDeletion(uid, PROVIDER,
                    new DataDeletionState("RUNNING", requestedAt, null, deleted), start);

            Instant deadline = start.plus(properties.syncTimeBudget());
            boolean complete = true;
            for (IntSupplier batch : List.<IntSupplier>of(
                    () -> sampleRepository.deleteBySource(uid, GoogleHealthDataPointMapper.SOURCE, BATCH_LIMIT),
                    () -> dailyRepository.deleteBySource(uid, GoogleHealthDataPointMapper.SOURCE, BATCH_LIMIT),
                    () -> sessionRepository.deleteBySource(uid, GoogleHealthDataPointMapper.SOURCE, BATCH_LIMIT))) {
                int removed;
                do {
                    if (!clock.instant().isBefore(deadline)) {
                        complete = false;
                        break;
                    }
                    removed = batch.getAsInt();
                    deleted += removed;
                } while (removed > 0);
                if (!complete) {
                    break;
                }
            }

            Instant now = clock.instant();
            DataDeletionState state;
            if (complete) {
                // Latest documents exist only if the AI/Dashboard bridge was ever enabled; deleting is a no-op otherwise.
                latestReadingsWriter.delete(uid);
                connectionRepository.clearMetricStates(uid, PROVIDER, now);
                state = new DataDeletionState("DONE", requestedAt, now, deleted);
                LOGGER.info("Google Health stored data deleted for uid={} documents={}", uid, deleted);
            } else {
                state = new DataDeletionState("RUNNING", requestedAt, null, deleted);
            }
            connectionRepository.updateDataDeletion(uid, PROVIDER, state, now);
            return new DataDeletionResponse(state.status(), state.requestedAt(), state.completedAt(),
                    state.deletedDocuments());
        } catch (RuntimeException exception) {
            connectionRepository.updateDataDeletion(uid, PROVIDER,
                    new DataDeletionState("FAILED", start, null, null), clock.instant());
            throw exception;
        } finally {
            connectionRepository.releaseLease(uid, PROVIDER, leaseOwner);
        }
    }
}
