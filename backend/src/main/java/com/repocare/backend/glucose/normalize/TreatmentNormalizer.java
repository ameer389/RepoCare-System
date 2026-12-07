package com.repocare.backend.glucose.normalize;

import static com.repocare.backend.glucose.normalize.GlucoseNormalizer.blankToNull;

import com.repocare.backend.glucose.model.BolusInitiation;
import com.repocare.backend.glucose.model.GlucoseSource;
import com.repocare.backend.glucose.model.IdentityBasis;
import com.repocare.backend.glucose.model.InsulinMeasure;
import com.repocare.backend.glucose.model.QualityFlag;
import com.repocare.backend.glucose.model.TreatmentEvent;
import com.repocare.backend.glucose.model.TreatmentType;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Validates treatment records and builds canonical {@link TreatmentEvent}s. Works on a whole batch because records
 * without a source id are numbered among identical events at the same time (see {@link CanonicalIds}).
 *
 * <p>Rules: a type is required; carbohydrate entries need a carbohydrate amount and boluses need an insulin amount;
 * amounts must be finite, non-negative and within the configured maxima. A missing amount stays {@code null} and is
 * never turned into zero. Initiation is classified only for events that carry insulin.
 */
public class TreatmentNormalizer {

    private final GlucoseValidationProperties limits;
    private final TimestampNormalizer timestamps;
    private final BolusInitiationClassifier classifier;

    public TreatmentNormalizer(GlucoseValidationProperties limits) {
        this.limits = limits;
        this.timestamps = new TimestampNormalizer(limits);
        this.classifier = new BolusInitiationClassifier(limits.automaticInitiationMarkers(),
                limits.manualInitiationMarkers());
    }

    /** One result per input record, in input order. */
    public List<Normalized<TreatmentEvent>> normalize(GlucoseSource source, List<RawTreatmentRecord> raws,
            Instant now) {
        List<Normalized<TreatmentEvent>> results = new ArrayList<>(raws.size());
        Map<String, Integer> ordinals = new HashMap<>();
        for (RawTreatmentRecord raw : raws) {
            results.add(normalizeOne(source, raw, now, ordinals));
        }
        return results;
    }

    private Normalized<TreatmentEvent> normalizeOne(GlucoseSource source, RawTreatmentRecord raw, Instant now,
            Map<String, Integer> ordinals) {
        if (raw == null) {
            return Normalized.rejected(RejectionReason.MISSING_RECORD);
        }
        if (!SourceFieldLimits.common(raw.sourceRecordId(), raw.timestamp(), raw.provenance())
                || !SourceFieldLimits.fits(raw.sourceEventType(), SourceFieldLimits.MAX_LABEL)
                || !SourceFieldLimits.evidence(raw.initiationEvidence())) {
            return Normalized.rejected(RejectionReason.FIELD_TOO_LONG);
        }
        TreatmentType type = raw.type();
        if (type == null) {
            return Normalized.rejected(RejectionReason.MISSING_TREATMENT_TYPE);
        }
        RejectionReason amounts = checkAmount(raw.carbsGrams(), limits.maxCarbsGrams());
        if (amounts == null) {
            amounts = checkAmount(raw.insulinUnits(), limits.maxInsulinUnits());
        }
        if (amounts == null) {
            amounts = checkAmount(raw.programmedInsulinUnits(), limits.maxInsulinUnits());
        }
        if (amounts != null) {
            return Normalized.rejected(amounts);
        }
        if (type == TreatmentType.CARBOHYDRATE && raw.carbsGrams() == null) {
            return Normalized.rejected(RejectionReason.MISSING_CARBS);
        }
        if (type.isBolus() && raw.insulinUnits() == null) {
            return Normalized.rejected(RejectionReason.MISSING_INSULIN);
        }
        InsulinMeasure measure = raw.insulinUnits() == null ? null
                : raw.insulinMeasure() == null ? InsulinMeasure.UNSPECIFIED : raw.insulinMeasure();
        if (raw.programmedInsulinUnits() != null && measure != InsulinMeasure.DELIVERED) {
            return Normalized.rejected(RejectionReason.INVALID_PROGRAMMED_INSULIN);
        }
        TimestampNormalizer.Result time = timestamps.normalize(raw.timestamp(), now);
        if (time.rejection() != null) {
            return Normalized.rejected(time.rejection());
        }
        Set<QualityFlag> flags = EnumSet.noneOf(QualityFlag.class);
        flags.addAll(time.flags());
        if (raw.deletedAtSource()) {
            flags.add(QualityFlag.DELETED_AT_SOURCE);
        }
        BolusInitiation initiation = null;
        if (raw.insulinUnits() != null) {
            BolusInitiationClassifier.Decision decision = classifier.classify(raw.initiationEvidence());
            initiation = decision.initiation();
            if (decision.conflicting()) {
                flags.add(QualityFlag.CONFLICTING_INITIATION_EVIDENCE);
            }
        }
        String sourceEventType = blankToNull(raw.sourceEventType());
        String sourceId = blankToNull(raw.sourceRecordId());
        IdentityBasis basis;
        String key;
        if (sourceId != null) {
            basis = IdentityBasis.SOURCE_RECORD_ID;
            key = CanonicalIds.treatmentFromSourceId(source, sourceId);
        } else {
            basis = IdentityBasis.FINGERPRINT;
            String base = CanonicalIds.treatmentFingerprintBase(source, time.instant(), type, sourceEventType,
                    raw.carbsGrams(), raw.insulinUnits(), measure);
            int ordinal = ordinals.merge(base, 1, Integer::sum) - 1;
            key = CanonicalIds.treatmentFingerprint(base, ordinal);
            flags.add(QualityFlag.IDENTITY_FROM_FINGERPRINT);
        }
        return Normalized.accepted(new TreatmentEvent(key, source, sourceId, basis, type, sourceEventType,
                time.instant(), time.original(), time.zoneUsed(), raw.carbsGrams(), raw.insulinUnits(), measure,
                raw.programmedInsulinUnits(), initiation, raw.initiationEvidence(), raw.sourceModifiedAt(), now, null,
                raw.provenance(), flags, null));
    }

    private static RejectionReason checkAmount(Double amount, double max) {
        if (amount == null) {
            return null;
        }
        if (!Double.isFinite(amount)) {
            return RejectionReason.NON_FINITE_VALUE;
        }
        if (amount < 0) {
            return RejectionReason.NEGATIVE_VALUE;
        }
        return amount > max ? RejectionReason.AMOUNT_OUT_OF_RANGE : null;
    }
}
