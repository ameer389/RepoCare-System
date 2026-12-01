package com.repocare.backend.glucose.nightscout;

/**
 * One HTTPS GET to a validated Nightscout site. Implementations never follow redirects, never log the path (the
 * token exchange carries the access key in it), and bound the response size.
 */
public interface NightscoutTransport {

    /**
     * @param site         the validated site; the request goes to {@code https://site.host()} only
     * @param pathAndQuery starts with {@code /}
     * @param bearer       JWT for {@code Authorization: Bearer}, or {@code null}
     * @throws TransportFailure on any network, TLS, DNS-policy or size failure (no detail that could leak a secret)
     */
    Response get(NightscoutSite site, String pathAndQuery, String bearer);

    /** @param retryAfterSeconds value of a numeric {@code Retry-After} header, or {@code null} */
    record Response(int status, byte[] body, Long retryAfterSeconds) {
    }

    /** The request did not produce an HTTP response (or produced an unusable one). */
    class TransportFailure extends RuntimeException {

        public TransportFailure(String category) {
            super(category);
        }
    }
}
