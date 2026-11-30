package com.repocare.backend.glucose.model;

/** What an insulin amount means, as stated by the source. */
public enum InsulinMeasure {
    /** The amount actually delivered. */
    DELIVERED,
    /** The amount requested (programmed); delivery may have been interrupted. */
    PROGRAMMED,
    /** The source gives an amount without saying which. */
    UNSPECIFIED
}
