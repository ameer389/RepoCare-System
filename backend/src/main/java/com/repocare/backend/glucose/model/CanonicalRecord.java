package com.repocare.backend.glucose.model;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Set;

/**
 * What the bucket merge needs from a canonical glucose reading or treatment event. Implementations are immutable.
 *
 * @param <T> the implementing record type
 */
public interface CanonicalRecord<T extends CanonicalRecord<T>> {

    /** Deterministic key, unique per source; see {@code CanonicalIds}. */
    String recordKey();

    /** The provider and connection the record came from. */
    GlucoseSource source();

    /** Whether the key comes from the source id (stable across time revisions) or a time/content fingerprint. */
    IdentityBasis identityBasis();

    /** The UTC instant the record describes: observation time or event time. */
    Instant time();

    /** The provider's own modification time of this revision, or {@code null} when it reports none. */
    Instant sourceModifiedAt();

    Set<QualityFlag> qualityFlags();

    /** Same measured/recorded content, ignoring bookkeeping (ingestion times, derived flags, conflicts). */
    boolean sameContent(T other);

    /** {@code incoming} replaces this record's content; first ingestion time is kept, {@code revisedAt = now}. */
    T revisedBy(T incoming, Instant now);

    /** This content is kept and marked {@link QualityFlag#REVISION_CONFLICT}; {@code incoming} is recorded beside it. */
    T withConflict(T incoming, Instant now);

    /** True when {@link #withConflict} with {@code incoming} would record nothing new. */
    boolean alreadyRecordsConflict(T incoming);

    T withSourceModifiedAt(Instant sourceModifiedAt);

    T withQualityFlags(Set<QualityFlag> flags);

    /** Whether a newer revision of this record lives in another bucket (this copy is history). */
    default boolean isSuperseded() {
        return qualityFlags().contains(QualityFlag.SUPERSEDED_BY_REVISION);
    }

    /** This copy, kept unchanged as revision history and marked {@link QualityFlag#SUPERSEDED_BY_REVISION}. */
    default T superseded() {
        Set<QualityFlag> flags = EnumSet.noneOf(QualityFlag.class);
        flags.addAll(qualityFlags());
        flags.add(QualityFlag.SUPERSEDED_BY_REVISION);
        return withQualityFlags(flags);
    }

    /** Whether analytics may count this record. Excluded records stay stored and visible. */
    default boolean countable() {
        return qualityFlags().stream().noneMatch(QualityFlag.EXCLUDING::contains);
    }

    /** The flags that describe the record itself: everything except merge and bucket-derived flags. */
    default Set<QualityFlag> intrinsicFlags() {
        Set<QualityFlag> flags = EnumSet.noneOf(QualityFlag.class);
        flags.addAll(qualityFlags());
        flags.removeAll(QualityFlag.DERIVED);
        flags.removeAll(QualityFlag.MERGE_STATE);
        return flags;
    }

    static Set<QualityFlag> copyFlags(Set<QualityFlag> flags) {
        return flags == null || flags.isEmpty() ? Set.of() : Set.copyOf(EnumSet.copyOf(flags));
    }
}
