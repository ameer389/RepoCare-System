package com.repocare.backend.glucose.history;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.firebase.document.DataProvenance;
import com.repocare.backend.firebase.repository.InMemoryGlucoseRecordRepository;
import com.repocare.backend.firebase.repository.InMemoryGlucoseSourceRepository;
import com.repocare.backend.glucose.GlucoseFixtures;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.HistoryResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.Reading;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.SourceSummary;
import com.repocare.backend.glucose.history.GlucoseHistoryService.InvalidRangeException;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.GlucoseIngestionService;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentType;
import com.repocare.backend.glucose.normalize.GlucoseNormalizer;
import com.repocare.backend.glucose.normalize.GlucoseValidationProperties;
import com.repocare.backend.glucose.normalize.RawGlucoseRecord;
import com.repocare.backend.glucose.normalize.RawTreatmentRecord;
import com.repocare.backend.glucose.normalize.SourceTimestamp;
import com.repocare.backend.glucose.normalize.TreatmentNormalizer;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class GlucoseHistoryServiceTests {

    private static final String UID = "user-a";
    private static final Instant NOW = Instant.parse("2026-11-30T12:00:00Z");
    private static final Instant T = Instant.parse("2026-11-20T08:00:00Z");
    private static final GlucoseSource NIGHTSCOUT = GlucoseFixtures.NIGHTSCOUT;
    private static final GlucoseSource CSV = new GlucoseSource(GlucoseProvider.CARELINK_CSV, "d0123456789abcdef01234567");
    private static final DataProvenance PROVENANCE = new DataProvenance("SYNTHETIC", "Test", "Test");

    private final InMemoryGlucoseRecordRepository records = new InMemoryGlucoseRecordRepository();
    private final InMemoryGlucoseSourceRepository sources = new InMemoryGlucoseSourceRepository();
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final GlucoseIngestionService ingestion = new GlucoseIngestionService(
            new GlucoseNormalizer(GlucoseValidationProperties.defaults()),
            new TreatmentNormalizer(GlucoseValidationProperties.defaults()), records, sources, clock);
    private final GlucoseHistoryService service = new GlucoseHistoryService(records, sources,
            new CrossSourceReconciler(CrossSourceReconciler.Policy.DEFAULT), clock);

    private static RawGlucoseRecord csv(Instant at, double mgDl, MeasurementType type) {
        String local = at.atZone(java.time.ZoneId.of("Asia/Riyadh")).toLocalDateTime().toString().replace('T', ' ');
        return new RawGlucoseRecord(null, mgDl, "mg/dL", SourceTimestamp.ofLocalText(local, "Asia/Riyadh"), null,
                null, type, PROVENANCE);
    }

    private static RawTreatmentRecord csvBolus(Instant at, double units) {
        String local = at.atZone(java.time.ZoneId.of("Asia/Riyadh")).toLocalDateTime().toString().replace('T', ' ');
        return new RawTreatmentRecord(null, TreatmentType.BOLUS, "BOLUS", SourceTimestamp.ofLocalText(local,
                "Asia/Riyadh"), null, null, units, InsulinMeasure.DELIVERED, null, List.of(), PROVENANCE);
    }

    @Test
    void aUserWithOnlyCsvImportsSeesTheirHistoryAndSources() {
        ingestion.ingestReadings(UID, CSV, List.of(csv(T, 120, MeasurementType.CGM),
                csv(T.plusSeconds(300), 125, MeasurementType.CGM), csv(T, 118, MeasurementType.METER)), null);

        HistoryResponse history = service.history(UID, T.minus(Duration.ofHours(1)), T.plus(Duration.ofHours(1)));

        assertThat(history.readings()).extracting(Reading::value).containsExactly(120.0, 125.0);
        assertThat(history.readings()).allSatisfy(r -> assertThat(r.provider()).isEqualTo("CARELINK_CSV"));
        assertThat(history.meterReadings()).extracting(Reading::value).containsExactly(118.0);
        assertThat(history.dataFrom()).isEqualTo(T);
        assertThat(history.dataTo()).isEqualTo(T.plusSeconds(300));

        SourceSummary summary = service.sources(UID).sources().get(0);
        assertThat(summary.kind()).isEqualTo("IMPORT");
        assertThat(summary.timeZone()).isEqualTo("Asia/Riyadh");
        assertThat(summary.readings().lastSuccessAt()).isEqualTo(NOW);
    }

    @Test
    void overlappingSourcesAreCountedOnceAndDisagreementsAreNotCounted() {
        ingestion.ingestReadings(UID, NIGHTSCOUT, List.of(GlucoseFixtures.reading("ns-1", T, 120),
                GlucoseFixtures.reading("ns-2", T.plusSeconds(300), 130)), null);
        ingestion.ingestReadings(UID, CSV, List.of(csv(T.plusSeconds(20), 120, MeasurementType.CGM),
                csv(T.plusSeconds(310), 150, MeasurementType.CGM), csv(T.plusSeconds(5), 120, MeasurementType.METER)),
                null);
        ingestion.ingestTreatments(UID, NIGHTSCOUT, List.of(GlucoseFixtures.bolus("b-1", T, 2.0, null)), null);
        ingestion.ingestTreatments(UID, CSV, List.of(csvBolus(T.plusSeconds(30), 2.0)), null);

        HistoryResponse history = service.history(UID, T.minus(Duration.ofHours(1)), T.plus(Duration.ofHours(1)));

        // Same value within 60 s: one reading, from the preferred source (Nightscout). Different value: neither.
        assertThat(history.readings()).extracting(Reading::value, Reading::provider)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(120.0, "NIGHTSCOUT"));
        assertThat(history.uncertain().readings()).isEqualTo(2);
        // The meter value is never paired with (or hidden by) a CGM value.
        assertThat(history.meterReadings()).extracting(Reading::value).containsExactly(120.0);
        assertThat(history.treatments()).singleElement().satisfies(t -> {
            assertThat(t.insulinUnits()).isEqualTo(2.0);
            assertThat(t.provider()).isEqualTo("NIGHTSCOUT");
        });
        assertThat(service.sources(UID).sources()).extracting(SourceSummary::provider, SourceSummary::kind)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("NIGHTSCOUT", "SYNC"),
                        org.assertj.core.groups.Tuple.tuple("CARELINK_CSV", "IMPORT"));
    }

    @Test
    void otherUsersDataIsNeverRead() {
        ingestion.ingestReadings("user-b", CSV, List.of(csv(T, 120, MeasurementType.CGM)), null);

        assertThat(service.history(UID, T.minus(Duration.ofHours(1)), T.plus(Duration.ofHours(1))).readings())
                .isEmpty();
        assertThat(service.sources(UID).sources()).isEmpty();
    }

    @Test
    void rangesMustBeForwardAndAtMost31Days() {
        assertThatThrownBy(() -> service.history(UID, T, T)).isInstanceOf(InvalidRangeException.class);
        assertThatThrownBy(() -> service.history(UID, T, T.minusSeconds(1))).isInstanceOf(InvalidRangeException.class);
        assertThatThrownBy(() -> service.history(UID, T.minus(Duration.ofDays(32)), T))
                .isInstanceOf(InvalidRangeException.class);
        HistoryResponse defaults = service.history(UID, null, null);
        assertThat(defaults.to()).isEqualTo(NOW);
        assertThat(defaults.from()).isEqualTo(NOW.minus(Duration.ofHours(24)));
    }
}
