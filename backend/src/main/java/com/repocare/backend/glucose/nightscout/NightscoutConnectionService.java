package com.repocare.backend.glucose.nightscout;

import com.repocare.backend.firebase.document.EncryptedValue;
import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.firebase.document.ProviderConnectionDocument;
import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.firebase.repository.ProviderConnectionRepository;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.nightscout.NightscoutException.Kind;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.CollectionCoverage;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.CoverageResponse;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.GlucoseResponse;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.LastRun;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.LatestReading;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.Reading;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.StatusResponse;
import com.repocare.backend.glucose.nightscout.dto.NightscoutDtos.Treatment;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Connect, status, disconnect and the read endpoints of the Nightscout integration. Every method is scoped to the
 * authenticated user's Firebase UID.
 */
public class NightscoutConnectionService {

    public static final String PROVIDER = "NIGHTSCOUT";
    static final Duration MAX_GLUCOSE_RANGE = Duration.ofDays(31);
    private static final Logger LOGGER = LoggerFactory.getLogger(NightscoutConnectionService.class);

    private final NightscoutProperties properties;
    private final NightscoutClient client;
    private final NightscoutCredentials credentials;
    private final ProviderConnectionRepository connections;
    private final GlucoseSourceRepository sources;
    private final GlucoseRecordRepository records;
    private final BoundedCalls bounded;
    private final Consumer<String> startInitialSync;
    private final Clock clock;

    public NightscoutConnectionService(NightscoutProperties properties, NightscoutClient client,
            NightscoutCredentials credentials, ProviderConnectionRepository connections,
            GlucoseSourceRepository sources, GlucoseRecordRepository records, BoundedCalls bounded,
            Consumer<String> startInitialSync, Clock clock) {
        this.properties = properties;
        this.client = client;
        this.credentials = credentials;
        this.connections = connections;
        this.sources = sources;
        this.records = records;
        this.bounded = bounded;
        this.startInitialSync = startInitialSync;
        this.clock = clock;
    }

    /**
     * Validates the site and key with Nightscout (API v3, key accepted, read-only, entries and treatments readable)
     * BEFORE anything is stored. Then replaces any previous connection: the old one is marked replaced first, which
     * deletes its credentials and sync lease, so a synchronization still running for it can neither write into the new
     * connection nor complete on it. Finally the initial synchronization is started in the background.
     */
    public StatusResponse connect(String uid, String siteUrl, String accessKey) {
        NightscoutSite site = NightscoutSite.parse(siteUrl, properties.trustedHostSuffixes());
        NightscoutClient.checkAccessKeyFormat(accessKey);
        client.checkApi(site);
        String jwt = client.exchangeToken(site, accessKey);
        client.checkPermissions(site, jwt);
        EncryptedValue session = credentials.seal(uid, site, accessKey);

        Instant issuedAt = clock.instant();
        Optional<ProviderConnectionDocument> existing = bounded.call(() -> connections.find(uid, PROVIDER));
        if (existing.isPresent() && !ProviderConnectionDocument.STATUS_DISCONNECTED.equals(existing.get().status())) {
            bounded.run(() -> connections.markNotConnected(uid, PROVIDER, ProviderConnectionDocument.STATUS_DISCONNECTED,
                    "REPLACED", issuedAt));
        }
        Instant createdAt = existing.map(ProviderConnectionDocument::createdAt).orElse(issuedAt);
        ProviderConnectionDocument connection = new ProviderConnectionDocument(uid, PROVIDER,
                ProviderConnectionDocument.STATUS_CONNECTED, site.host(), null,
                List.of("entries:read", "treatments:read"), null, List.of(), Map.of(), null, null, null, null, issuedAt,
                null, createdAt == null ? issuedAt : createdAt, issuedAt, session, null);
        boolean saved = bounded.call(() -> connections.saveConnectedIfNotSuperseded(connection, issuedAt));
        if (saved) {
            bounded.run(() -> connections.scheduleSync(uid, PROVIDER, issuedAt, issuedAt));
            LOGGER.info("Nightscout connected: initial synchronization starting");
            startInitialSync.accept(uid);
        }
        return status(uid);
    }

    /** Deletes the stored credentials and stops synchronization. Stored glucose data is kept. */
    public StatusResponse disconnect(String uid) {
        Optional<ProviderConnectionDocument> existing = bounded.call(() -> connections.find(uid, PROVIDER));
        if (existing.isPresent() && !ProviderConnectionDocument.STATUS_DISCONNECTED.equals(existing.get().status())) {
            bounded.run(() -> connections.markNotConnected(uid, PROVIDER, ProviderConnectionDocument.STATUS_DISCONNECTED,
                    "USER_DISCONNECTED", clock.instant()));
            LOGGER.info("Nightscout disconnected; stored glucose data kept");
        }
        return status(uid);
    }

    public StatusResponse status(String uid) {
        Optional<ProviderConnectionDocument> found = bounded.call(() -> connections.find(uid, PROVIDER));
        if (found.isEmpty()) {
            return new StatusResponse("NOT_CONNECTED", null, null, null, null, null, null, null,
                    properties.scheduler().enabled(), null);
        }
        ProviderConnectionDocument connection = found.get();
        Instant now = clock.instant();
        ProviderConnectionDocument.SyncSchedule schedule = connection.syncSchedule();
        LatestReading latest = null;
        Long ageMinutes = null;
        Optional<GlucoseSource> source = source(connection);
        if (source.isPresent()) {
            GlucoseReading reading = latestReading(uid, source.get());
            if (reading != null) {
                latest = new LatestReading(reading.observedAt(), reading.valueMgDl(),
                        reading.trend() == null ? null : reading.trend().name());
                ageMinutes = Math.max(0, Duration.between(reading.observedAt(), now).toMinutes());
            }
        }
        String state = state(connection, schedule, latest, now);
        return new StatusResponse(state, connection.providerUserId(), connection.connectedAt(),
                connection.lastSyncAt(), schedule == null ? null : schedule.lastAttemptAt(),
                connection.lastSyncResult(), latest, ageMinutes, properties.scheduler().enabled(),
                ProviderConnectionDocument.STATUS_CONNECTED.equals(connection.status()) && schedule != null
                        ? schedule.nextSyncAt() : null);
    }

    private String state(ProviderConnectionDocument connection, ProviderConnectionDocument.SyncSchedule schedule,
            LatestReading latest, Instant now) {
        if (ProviderConnectionDocument.STATUS_NEEDS_REAUTH.equals(connection.status())) {
            return "AUTH_FAILED";
        }
        if (!ProviderConnectionDocument.STATUS_CONNECTED.equals(connection.status())) {
            return "DISCONNECTED";
        }
        if (schedule != null && schedule.leaseExpiresAt() != null && schedule.leaseExpiresAt().isAfter(now)) {
            return "SYNCING";
        }
        String result = connection.lastSyncResult();
        if (result == null) {
            return "CONNECTED";
        }
        if (result.startsWith("FAILED_")) {
            return "UPSTREAM_ERROR";
        }
        if (latest == null) {
            return "NO_DATA";
        }
        return Duration.between(latest.recordedAt(), now).compareTo(properties.staleAfter()) > 0 ? "STALE" : "SYNCED";
    }

    /** Countable stored records of the current (or last) Nightscout source, chronological. No statistics. */
    public GlucoseResponse glucose(String uid, Instant from, Instant to) {
        Instant end = to == null ? clock.instant() : to;
        Instant start = from == null ? end.minus(Duration.ofHours(24)) : from;
        if (!start.isBefore(end) || Duration.between(start, end).compareTo(MAX_GLUCOSE_RANGE) > 0) {
            throw new NightscoutException(Kind.INVALID_RANGE);
        }
        GlucoseSource source = bounded.call(() -> connections.find(uid, PROVIDER)).flatMap(this::source)
                .orElseThrow(() -> new NightscoutException(Kind.NOT_CONNECTED));
        List<Reading> readings = records.findReadings(uid, source, start, end).stream()
                .filter(GlucoseReading::countable)
                .map(reading -> new Reading(reading.observedAt(), reading.valueMgDl(), "mg/dL",
                        reading.trend() == null ? null : reading.trend().name()))
                .toList();
        List<Treatment> treatments = records.findTreatments(uid, source, start, end).stream()
                .filter(TreatmentEvent::countable)
                .map(event -> new Treatment(event.occurredAt(), event.type().name(), event.carbsGrams(),
                        event.insulinUnits(), event.insulinMeasure() == null ? null : event.insulinMeasure().name(),
                        event.bolusInitiation() == null ? null : event.bolusInitiation().name()))
                .toList();
        return new GlucoseResponse(start, end, readings, treatments);
    }

    public CoverageResponse coverage(String uid) {
        Optional<GlucoseSourceDocument> document = bounded.call(() -> connections.find(uid, PROVIDER))
                .flatMap(this::source)
                .flatMap(source -> sources.find(uid, source));
        GlucoseSourceDocument.CollectionState readings = document.map(d -> d.state(GlucoseCollection.READINGS))
                .orElse(GlucoseSourceDocument.CollectionState.EMPTY);
        GlucoseSourceDocument.CollectionState treatments = document.map(d -> d.state(GlucoseCollection.TREATMENTS))
                .orElse(GlucoseSourceDocument.CollectionState.EMPTY);
        Double days = readings.coverageFrom() == null || readings.coverageTo() == null ? null
                : Math.round(Duration.between(readings.coverageFrom(), readings.coverageTo()).toMinutes() / 144.0)
                        / 10.0;
        return new CoverageResponse((int) properties.initialHistory().toDays(), days, coverage(readings),
                coverage(treatments));
    }

    private static CollectionCoverage coverage(GlucoseSourceDocument.CollectionState state) {
        RunSummary run = state.lastRun();
        LastRun last = run == null ? null : new LastRun(run.at(), run.status().name(), run.received(), run.accepted(),
                run.rejected(), run.failed());
        return new CollectionCoverage(state.coverageFrom(), state.coverageTo(), state.lastSuccessAt(), last);
    }

    /** The newest countable reading at or before the coverage end (looking back at most three buckets). */
    private GlucoseReading latestReading(String uid, GlucoseSource source) {
        Instant newest = sources.find(uid, source).map(d -> d.state(GlucoseCollection.READINGS).coverageTo())
                .orElse(null);
        if (newest == null) {
            return null;
        }
        Instant to = newest.plus(1, ChronoUnit.MICROS);
        List<GlucoseReading> window = records.findReadings(uid, source,
                GlucoseBuckets.start(newest).minus(GlucoseBuckets.SIZE.multipliedBy(2)), to);
        for (int i = window.size() - 1; i >= 0; i--) {
            if (window.get(i).countable()) {
                return window.get(i);
            }
        }
        return null;
    }

    /** The glucose source of a connection: its site host decides the connection id. */
    Optional<GlucoseSource> source(ProviderConnectionDocument connection) {
        String host = connection.providerUserId();
        if (host == null || host.isBlank()) {
            return Optional.empty();
        }
        return Optional.of(new GlucoseSource(GlucoseProvider.NIGHTSCOUT, new NightscoutSite(host).connectionId()));
    }
}
