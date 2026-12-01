package com.repocare.backend.glucose.nightscout;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.repocare.backend.firebase.repository.InMemoryGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseSourceRepository;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import com.repocare.backend.sensor.googlehealth.GoogleHealthTokenCipher;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

/** Wires the real Nightscout services to fakes and in-memory stores, with a controllable clock. Synthetic only. */
final class NightscoutTestHarness {

    static final Instant NOW = Instant.parse("2026-12-01T10:00:00Z");
    static final String UID = "user-a";
    static final String SITE = "https://test-site.nightscoutpro.com";

    static final class MutableClock extends Clock {
        volatile Instant instant;

        MutableClock(Instant instant) {
            this.instant = instant;
        }

        void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    final MutableClock clock = new MutableClock(NOW);
    final FakeNightscout upstream = new FakeNightscout();
    final FakeConnections connections = new FakeConnections();
    final InMemoryGlucoseRecordRepository records = new InMemoryGlucoseRecordRepository();
    final InMemoryGlucoseSourceRepository sources = new InMemoryGlucoseSourceRepository();
    final List<String> initialSyncs = new ArrayList<>();
    final NightscoutProperties properties;
    final NightscoutCredentials credentials;
    final BoundedCalls bounded = new BoundedCalls(Duration.ofSeconds(2), 4);
    final NightscoutConnectionService connectionService;
    final NightscoutSyncService syncService;

    NightscoutTestHarness() {
        this(500, 40);
    }

    NightscoutTestHarness(int pageSize, int maxPages) {
        properties = new NightscoutProperties(true, null, null, null, null, null, null, pageSize, maxPages, null, null,
                null, null, null, null, null, null, null, null, null, null, null, null);
        ObjectMapper json = new ObjectMapper();
        byte[] key = new byte[32];
        new SecureRandom().nextBytes(key);
        credentials = new NightscoutCredentials(new GoogleHealthTokenCipher(
                "k1:" + Base64.getEncoder().encodeToString(key), "k1", new SecureRandom()), json);
        NightscoutClient client = new NightscoutClient(upstream, json);
        GlucoseIngestionService ingestion = new GlucoseIngestionService(
                new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
                new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
        records.fenceHolds = connections::fenceHolds;
        sources.fenceHolds = connections::fenceHolds;
        connectionService = new NightscoutConnectionService(properties, client, credentials, connections, sources,
                records, bounded, initialSyncs::add, clock);
        syncService = new NightscoutSyncService(properties, client, credentials, connections, sources, ingestion,
                connectionService, bounded, clock);
    }

    void connect() {
        connectionService.connect(UID, SITE, FakeNightscout.KEY);
    }

    /** {@code count} five-minute CGM entries ending at {@code end}, modified when "uploaded" (their own time). */
    void entries(Instant end, int count) {
        for (int i = 0; i < count; i++) {
            Instant at = end.minus(Duration.ofMinutes(5L * (count - 1 - i)));
            upstream.entry("e-" + at.toEpochMilli(), at, 100 + (i % 120), at.toEpochMilli());
        }
    }
}
