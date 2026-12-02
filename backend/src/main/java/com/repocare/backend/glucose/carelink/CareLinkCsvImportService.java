package com.repocare.backend.glucose.carelink;

import com.repocare.backend.firebase.FirestorePersistenceException;
import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.glucose.carelink.CareLinkCsvException.Kind;
import com.repocare.backend.glucose.carelink.CareLinkCsvMapper.DeviceBatch;
import com.repocare.backend.glucose.carelink.CareLinkCsvMapper.FactKind;
import com.repocare.backend.glucose.carelink.CareLinkCsvMapper.Mapped;
import com.repocare.backend.glucose.carelink.CareLinkCsvMapper.Tally;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportResponse;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.ImportedSource;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.RecordCounts;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.Rows;
import com.repocare.backend.glucose.carelink.dto.CareLinkImportDtos.Totals;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.ingest.IngestionReport;
import com.repocare.backend.glucose.ingest.IngestionReport.RecordResult;
import com.repocare.backend.glucose.ingest.IngestionStatus;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.TreatmentEvent;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Imports one CareLink Personal CSV export for one user, synchronously: parse, map, then ingest through the shared
 * {@link GlucoseIngestionService} into the canonical collections, as provider {@code CARELINK_CSV}.
 *
 * <ul>
 *   <li><b>Source identity</b>: one logical source per pump, stable across exports: a per-user pseudonym of the
 *       device serial number ({@code d} + 24 hex characters of SHA-256). The serial itself is never stored, logged or
 *       returned. The file name, a file hash and the CSV {@code Index} column are never identity.</li>
 *   <li><b>Idempotent</b>: records are keyed by time (and content, for treatments), so re-importing the same or an
 *       overlapping export only adds what is new; partial failures are retryable.</li>
 *   <li><b>Independent of Nightscout</b>: its own source, never a Nightscout checkpoint (no checkpoint at all).
 *       Overlap with Nightscout data is reconciled only when reading.</li>
 *   <li><b>Time zone</b>: required and confirmed by the user. A later import of the same device in a different zone
 *       is refused unless the change is confirmed, because it would shift every time.</li>
 *   <li>The raw file is never written anywhere: it is processed in memory and dropped.</li>
 * </ul>
 */
public class CareLinkCsvImportService {

    private static final Logger log = LoggerFactory.getLogger(CareLinkCsvImportService.class);
    static final GlucoseProvider PROVIDER = GlucoseProvider.CARELINK_CSV;

    private final CareLinkCsvParser parser;
    private final CareLinkCsvMapper mapper;
    private final GlucoseIngestionService ingestion;
    private final GlucoseRecordRepository records;
    private final GlucoseSourceRepository sources;
    private final Clock clock;
    /** Users with an import running in this process. Concurrent imports are safe anyway (idempotent merges). */
    private final Set<String> running = ConcurrentHashMap.newKeySet();

    public CareLinkCsvImportService(CareLinkCsvProperties properties, GlucoseIngestionService ingestion,
            GlucoseRecordRepository records, GlucoseSourceRepository sources, Clock clock) {
        this.parser = new CareLinkCsvParser(properties);
        this.mapper = new CareLinkCsvMapper(properties.maxSpan());
        this.ingestion = ingestion;
        this.records = records;
        this.sources = sources;
        this.clock = clock;
    }

    /**
     * @param uid                   the authenticated user's Firebase UID
     * @param bytes                 the file content (already size-checked by the caller)
     * @param timeZone              the IANA zone the user confirmed for the export's local times
     * @param confirmTimeZoneChange the user confirmed a zone different from earlier imports of the same device
     */
    public ImportResponse importExport(String uid, byte[] bytes, String timeZone, boolean confirmTimeZoneChange) {
        ZoneId zone = zone(timeZone);
        if (!running.add(uid)) {
            throw new CareLinkCsvException(Kind.IMPORT_IN_PROGRESS);
        }
        try {
            long started = System.nanoTime();
            CareLinkCsvParser.Export export = parser.parse(bytes);
            Mapped mapped = mapper.map(export, zone);
            List<ImportedSource> imported = new ArrayList<>();
            List<Ingested> ingested = new ArrayList<>();
            List<GlucoseSource> deviceSources = new ArrayList<>();
            for (DeviceBatch device : mapped.devices()) {
                deviceSources.add(source(uid, device.device().serial()));
            }
            if (!confirmTimeZoneChange) {
                for (GlucoseSource source : deviceSources) {
                    previousZone(uid, source).filter(previous -> !previous.equals(zone.getId()))
                            .ifPresent(previous -> {
                                throw new CareLinkCsvException(Kind.TIMEZONE_MISMATCH, previous);
                            });
                }
            }
            for (int i = 0; i < mapped.devices().size(); i++) {
                DeviceBatch device = mapped.devices().get(i);
                GlucoseSource source = deviceSources.get(i);
                imported.add(new ImportedSource(PROVIDER.name(), source.connectionId(), device.device().model()));
                IngestionReport readings = ingestion.ingestReadings(uid, source, device.readings(), null);
                IngestionReport treatments = ingestion.ingestTreatments(uid, source, device.treatments(), null);
                ingested.add(new Ingested(device, readings, treatments));
            }
            ImportResponse response = response(mapped.tally(), zone, imported, ingested);
            log.info("CareLink CSV import: result={}, devices={}, rows={}, accepted={}, duplicate={}, rejected={}, "
                            + "unsupported={}, uncertain={}, failed={}, elapsedMs={}", response.result(),
                    imported.size(), response.rows().total(), response.totals().accepted(),
                    response.totals().duplicate(), response.totals().rejected(), response.totals().unsupported(),
                    response.totals().uncertain(), response.totals().failed(),
                    (System.nanoTime() - started) / 1_000_000);
            return response;
        } finally {
            running.remove(uid);
        }
    }

    /** A region zone such as {@code Asia/Riyadh}. Fixed offsets and {@code Etc/*} zones are refused. */
    static ZoneId zone(String timeZone) {
        if (timeZone == null || timeZone.isBlank()) {
            throw new CareLinkCsvException(Kind.MISSING_TIMEZONE);
        }
        String id = timeZone.trim();
        if (id.length() > 64 || !id.contains("/") || id.startsWith("Etc/") || id.startsWith("SystemV/")
                || !ZoneId.getAvailableZoneIds().contains(id)) {
            throw new CareLinkCsvException(Kind.INVALID_TIMEZONE);
        }
        return ZoneId.of(id);
    }

    /** The stable, per-user pseudonymous source of one device. */
    static GlucoseSource source(String uid, String serial) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(
                    String.join("|", "repocare-carelink-csv-device", "v1", uid, serial)
                            .getBytes(StandardCharsets.UTF_8));
            return new GlucoseSource(PROVIDER, "d" + HexFormat.of().formatHex(digest, 0, 12));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every JVM.", impossible);
        }
    }

    /** The zone used by the latest stored record of this source, if it has any. */
    private Optional<String> previousZone(String uid, GlucoseSource source) {
        try {
            Optional<GlucoseSourceDocument> document = sources.find(uid, source);
            if (document.isEmpty()) {
                return Optional.empty();
            }
            Instant readingsTo = document.get().state(GlucoseCollection.READINGS).coverageTo();
            if (readingsTo != null) {
                Optional<String> zone = latestZone(records.findReadings(uid, source, GlucoseBuckets.start(readingsTo),
                        readingsTo.plus(1, ChronoUnit.MICROS)), GlucoseReading::originalTimeZone);
                if (zone.isPresent()) {
                    return zone;
                }
            }
            Instant treatmentsTo = document.get().state(GlucoseCollection.TREATMENTS).coverageTo();
            if (treatmentsTo != null) {
                return latestZone(records.findTreatments(uid, source, GlucoseBuckets.start(treatmentsTo),
                        treatmentsTo.plus(1, ChronoUnit.MICROS)), TreatmentEvent::originalTimeZone);
            }
            return Optional.empty();
        } catch (FirestorePersistenceException unavailable) {
            throw new CareLinkCsvException(Kind.STORAGE_FAILURE);
        }
    }

    private static <T> Optional<String> latestZone(List<T> window, Function<T, String> zoneOf) {
        for (int i = window.size() - 1; i >= 0; i--) {
            String zone = zoneOf.apply(window.get(i));
            if (zone != null) {
                return Optional.of(zone);
            }
        }
        return Optional.empty();
    }

    private record Ingested(DeviceBatch device, IngestionReport readings, IngestionReport treatments) {
    }

    private static final class Counter {
        int received;
        int accepted;
        int updated;
        int duplicate;
        int conflicting;
        int rejected;
        int failed;
        final Map<String, Integer> reasons = new TreeMap<>();

        RecordCounts freeze() {
            return new RecordCounts(received, accepted, updated, duplicate, conflicting, rejected, failed,
                    Map.copyOf(reasons));
        }
    }

    private ImportResponse response(Tally tally, ZoneId zone, List<ImportedSource> imported, List<Ingested> ingested) {
        Map<FactKind, Counter> counters = new EnumMap<>(FactKind.class);
        for (FactKind kind : FactKind.values()) {
            counters.put(kind, new Counter());
        }
        boolean failed = false;
        for (Ingested batch : ingested) {
            failed |= count(batch.readings(), batch.device().readingKinds(), counters);
            failed |= count(batch.treatments(), batch.device().treatmentKinds(), counters);
        }
        Map<String, RecordCounts> byKind = new LinkedHashMap<>();
        int accepted = 0;
        int updated = 0;
        int duplicate = 0;
        int rejected = sum(tally.rejected());
        int conflicting = 0;
        int failedRecords = 0;
        for (Map.Entry<FactKind, Counter> entry : counters.entrySet()) {
            Counter counter = entry.getValue();
            byKind.put(entry.getKey().name(), counter.freeze());
            accepted += counter.accepted;
            updated += counter.updated;
            duplicate += counter.duplicate;
            rejected += counter.rejected;
            conflicting += counter.conflicting;
            failedRecords += counter.failed;
        }
        Totals totals = new Totals(accepted, updated, duplicate, rejected, sum(tally.unsupported()),
                sum(tally.uncertain()) + conflicting, failedRecords);
        String result = failed ? "PARTIAL_FAILURE"
                : accepted + updated == 0 && duplicate > 0 ? "ALREADY_IMPORTED" : "SUCCEEDED";
        Rows rows = new Rows(tally.rows(), tally.imported(), tally.linked(), tally.unsupported(), tally.uncertain(),
                tally.rejected());
        return new ImportResponse(result, zone.getId(), clock.instant(), tally.observedFrom(), tally.observedTo(),
                List.copyOf(imported), totals, byKind, rows, tally.warnings(), false);
    }

    /** Adds one report's outcomes by kind; returns whether it did not fully succeed. */
    private static boolean count(IngestionReport report, List<FactKind> kinds, Map<FactKind, Counter> counters) {
        for (RecordResult result : report.records()) {
            Counter counter = counters.get(kinds.get(result.index()));
            counter.received++;
            switch (result.outcome()) {
                case ACCEPTED -> counter.accepted++;
                case UPDATED -> counter.updated++;
                case DUPLICATE -> counter.duplicate++;
                case STALE, CONFLICTING -> counter.conflicting++;
                case REJECTED -> {
                    counter.rejected++;
                    counter.reasons.merge(result.rejection().name(), 1, Integer::sum);
                }
                case FAILED -> counter.failed++;
                default -> throw new IllegalStateException();
            }
        }
        return report.status() != IngestionStatus.SUCCEEDED;
    }

    private static int sum(Map<String, Integer> counts) {
        return counts.values().stream().mapToInt(Integer::intValue).sum();
    }
}
