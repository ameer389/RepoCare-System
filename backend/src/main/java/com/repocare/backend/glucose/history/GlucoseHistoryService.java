package com.repocare.backend.glucose.history;

import com.repocare.backend.firebase.document.GlucoseSourceDocument;
import com.repocare.backend.firebase.document.GlucoseSourceDocument.CollectionState;
import com.repocare.backend.firebase.repository.GlucoseRecordRepository;
import com.repocare.backend.firebase.repository.GlucoseSourceRepository;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.CollectionCoverage;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.HistoryResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.LastRun;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.Reading;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.SourceSummary;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.SourcesResponse;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.Treatment;
import com.repocare.backend.glucose.history.GlucoseHistoryDtos.Uncertain;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler.Match;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler.ReconciledReading;
import com.repocare.backend.glucose.ingest.CrossSourceReconciler.ReconciledTreatment;
import com.repocare.backend.glucose.ingest.GlucoseBuckets;
import com.repocare.backend.glucose.ingest.GlucoseCollection;
import com.repocare.backend.glucose.ingest.RunSummary;
import com.repocare.backend.glucose.model.GlucoseProvider;
import com.repocare.backend.glucose.model.GlucoseReading;
import com.repocare.backend.glucose.model.MeasurementType;
import com.repocare.backend.glucose.model.TreatmentEvent;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Read side of Glucose Insights over EVERY source of a user (Nightscout and CareLink CSV): what is stored, and one
 * reconciled history. Read-only; nothing is written. Data stays readable after a Nightscout disconnect, and a user
 * with only CSV imports sees the same history.
 */
public class GlucoseHistoryService {

    static final Duration MAX_RANGE = Duration.ofDays(31);

    private final GlucoseRecordRepository records;
    private final GlucoseSourceRepository sources;
    private final CrossSourceReconciler reconciler;
    private final Clock clock;

    public GlucoseHistoryService(GlucoseRecordRepository records, GlucoseSourceRepository sources,
            CrossSourceReconciler reconciler, Clock clock) {
        this.records = records;
        this.sources = sources;
        this.reconciler = reconciler;
        this.clock = clock;
    }

    /** Thrown for a range that is empty, reversed or longer than {@link #MAX_RANGE}. */
    public static class InvalidRangeException extends RuntimeException {
        public InvalidRangeException() {
            super("The requested time range is not valid.");
        }
    }

    public SourcesResponse sources(String uid) {
        List<SourceSummary> summaries = new ArrayList<>();
        for (GlucoseSourceDocument document : ordered(sources.findAll(uid))) {
            boolean imported = document.source().provider() == GlucoseProvider.CARELINK_CSV;
            summaries.add(new SourceSummary(document.source().provider().name(), document.source().connectionId(),
                    imported ? "IMPORT" : "SYNC", imported ? importZone(uid, document) : null,
                    coverage(document.state(GlucoseCollection.READINGS)),
                    coverage(document.state(GlucoseCollection.TREATMENTS))));
        }
        return new SourcesResponse(List.copyOf(summaries));
    }

    public HistoryResponse history(String uid, Instant from, Instant to) {
        Instant end = to == null ? clock.instant() : to;
        Instant start = from == null ? end.minus(Duration.ofHours(24)) : from;
        if (!start.isBefore(end) || Duration.between(start, end).compareTo(MAX_RANGE) > 0) {
            throw new InvalidRangeException();
        }
        List<GlucoseReading> readings = new ArrayList<>();
        List<TreatmentEvent> treatments = new ArrayList<>();
        Instant dataFrom = null;
        Instant dataTo = null;
        for (GlucoseSourceDocument document : ordered(sources.findAll(uid))) {
            CollectionState readingState = document.state(GlucoseCollection.READINGS);
            CollectionState treatmentState = document.state(GlucoseCollection.TREATMENTS);
            if (readingState.coverageFrom() != null
                    && (dataFrom == null || readingState.coverageFrom().isBefore(dataFrom))) {
                dataFrom = readingState.coverageFrom();
            }
            if (readingState.coverageTo() != null && (dataTo == null || readingState.coverageTo().isAfter(dataTo))) {
                dataTo = readingState.coverageTo();
            }
            if (overlaps(readingState, start, end)) {
                readings.addAll(records.findReadings(uid, document.source(), start, end));
            }
            if (overlaps(treatmentState, start, end)) {
                treatments.addAll(records.findTreatments(uid, document.source(), start, end));
            }
        }
        List<Reading> cgm = new ArrayList<>();
        List<Reading> meter = new ArrayList<>();
        int uncertainReadings = 0;
        for (ReconciledReading item : reconciler.reconcileReadings(readings)) {
            if (item.glucose().match() == Match.AMBIGUOUS_ACROSS_SOURCES) {
                uncertainReadings++;
            }
            if (!item.glucose().counted()) {
                continue;
            }
            GlucoseReading reading = item.reading();
            Reading out = new Reading(reading.observedAt(), reading.valueMgDl(), "mg/dL",
                    reading.source().provider().name());
            if (reading.measurementType() == MeasurementType.CGM) {
                cgm.add(out);
            } else if (reading.measurementType() == MeasurementType.METER) {
                meter.add(out);
            }
        }
        List<Treatment> events = new ArrayList<>();
        int uncertainInsulin = 0;
        int uncertainCarbs = 0;
        for (ReconciledTreatment item : reconciler.reconcileTreatments(treatments)) {
            boolean insulin = item.insulin() != null && item.insulin().counted();
            boolean carbs = item.carbs() != null && item.carbs().counted();
            if (item.insulin() != null && item.insulin().match() == Match.AMBIGUOUS_ACROSS_SOURCES) {
                uncertainInsulin++;
            }
            if (item.carbs() != null && item.carbs().match() == Match.AMBIGUOUS_ACROSS_SOURCES) {
                uncertainCarbs++;
            }
            if (!insulin && !carbs) {
                continue;
            }
            TreatmentEvent event = item.event();
            events.add(new Treatment(event.occurredAt(), event.type().name(), carbs ? event.carbsGrams() : null,
                    insulin ? event.insulinUnits() : null,
                    insulin && event.insulinMeasure() != null ? event.insulinMeasure().name() : null,
                    insulin && event.bolusInitiation() != null ? event.bolusInitiation().name() : null,
                    event.source().provider().name()));
        }
        return new HistoryResponse(start, end, dataFrom, dataTo, List.copyOf(cgm), List.copyOf(meter),
                List.copyOf(events), new Uncertain(uncertainReadings, uncertainInsulin, uncertainCarbs));
    }

    private static boolean overlaps(CollectionState state, Instant start, Instant end) {
        return state.coverageFrom() != null && state.coverageTo() != null && state.coverageFrom().isBefore(end)
                && !state.coverageTo().isBefore(start);
    }

    /** Deterministic order: provider, then source id. */
    private static List<GlucoseSourceDocument> ordered(List<GlucoseSourceDocument> documents) {
        List<GlucoseSourceDocument> list = new ArrayList<>(documents);
        list.sort(Comparator.comparing((GlucoseSourceDocument d) -> d.source().provider())
                .thenComparing(d -> d.source().connectionId()));
        return list;
    }

    /** The zone the latest stored reading of an import was read in. */
    private String importZone(String uid, GlucoseSourceDocument document) {
        Instant newest = document.state(GlucoseCollection.READINGS).coverageTo();
        if (newest == null) {
            return null;
        }
        List<GlucoseReading> window = records.findReadings(uid, document.source(), GlucoseBuckets.start(newest),
                newest.plus(1, ChronoUnit.MICROS));
        for (int i = window.size() - 1; i >= 0; i--) {
            if (window.get(i).originalTimeZone() != null) {
                return window.get(i).originalTimeZone();
            }
        }
        return null;
    }

    private static CollectionCoverage coverage(CollectionState state) {
        RunSummary run = state.lastRun();
        LastRun last = run == null ? null : new LastRun(run.at(), run.status().name(), run.received(), run.accepted(),
                run.duplicate(), run.rejected(), run.failed());
        return new CollectionCoverage(state.coverageFrom(), state.coverageTo(), state.lastSuccessAt(), last);
    }
}
