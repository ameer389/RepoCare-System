package com.repocare.backend.sensor.medtronic.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Starts (or restarts) a Medtronic connection. Only the CareLink username is taken — never a password; the user signs
 * in on Medtronic's own page.
 *
 * @param careLinkUsername CareLink account username; required by CareLink in every data request
 * @param region           {@code EU} or {@code US}; defaults to {@code REPOCARE_MEDTRONIC_REGION}
 * @param countryCode      ISO-3166 alpha-2, lowercase; defaults to {@code REPOCARE_MEDTRONIC_COUNTRY_CODE}
 * @param password         declared only so a client that sends one is refused (422) instead of silently ignored
 */
public record ConnectMedtronicRequest(
        @NotBlank
        @Size(max = 254)
        @Pattern(regexp = "^\\S(?:[^\\p{Cntrl}]*\\S)?$", message = "must not contain control characters or surrounding spaces")
        String careLinkUsername,
        @Pattern(regexp = "^(EU|US)$", message = "must be EU or US")
        String region,
        @Pattern(regexp = "^[a-z]{2}$", message = "must be a lowercase 2-letter country code")
        String countryCode,
        @Null(message = "is never accepted; sign in on Medtronic's page instead")
        String password
) {

    public ConnectMedtronicRequest(String careLinkUsername, String region, String countryCode) {
        this(careLinkUsername, region, countryCode, null);
    }

    @Override
    public String toString() {
        return "ConnectMedtronicRequest[redacted]";
    }
}
