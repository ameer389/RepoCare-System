package com.repocare.backend.glucose.model;

/** What a canonical record key was derived from. */
public enum IdentityBasis {
    /** The provider's own stable record id (for example a Nightscout identifier). */
    SOURCE_RECORD_ID,
    /** No source id was available; the key is a fingerprint of the record's time and content. */
    FINGERPRINT
}
