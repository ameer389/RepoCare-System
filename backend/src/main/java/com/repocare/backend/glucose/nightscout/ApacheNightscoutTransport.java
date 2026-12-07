package com.repocare.backend.glucose.nightscout;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.Locale;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpGet;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.util.Timeout;

/**
 * Production {@link NightscoutTransport} on Apache HttpClient 5.
 *
 * <ul>
 *   <li>Name resolution goes through {@link PolicyDnsResolver}: only trusted hosts, and only if EVERY resolved address
 *       is public. The connection is opened to those same addresses, so a DNS answer cannot switch to an internal
 *       address after the check (rebinding).</li>
 *   <li>HTTPS only (the URI is always built from the validated host), standard certificate and host-name
 *       verification, no redirects, no cookies, no automatic retries, bounded timeouts and response size.</li>
 *   <li>Nothing about the request is logged here; the token exchange path contains the access key.</li>
 * </ul>
 */
public class ApacheNightscoutTransport implements NightscoutTransport, AutoCloseable {

    private final CloseableHttpClient http;
    private final long maxResponseBytes;

    public ApacheNightscoutTransport(NightscoutProperties properties) {
        this(properties, new PolicyDnsResolver(properties.trustedHostSuffixes(), InetAddress::getAllByName));
    }

    ApacheNightscoutTransport(NightscoutProperties properties, DnsResolver resolver) {
        this.maxResponseBytes = properties.maxResponseBytes();
        var connections = PoolingHttpClientConnectionManagerBuilder.create()
                .setDnsResolver(resolver)
                .setMaxConnTotal(20)
                .setMaxConnPerRoute(4)
                .setDefaultConnectionConfig(ConnectionConfig.custom()
                        .setConnectTimeout(Timeout.of(properties.connectTimeout()))
                        .setSocketTimeout(Timeout.of(properties.readTimeout()))
                        .build())
                .build();
        this.http = HttpClients.custom()
                .setConnectionManager(connections)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setRedirectsEnabled(false)
                        .setResponseTimeout(Timeout.of(properties.readTimeout()))
                        .build())
                .disableRedirectHandling()
                .disableCookieManagement()
                .disableAutomaticRetries()
                .disableAuthCaching()
                .build();
    }

    @Override
    public Response get(NightscoutSite site, String pathAndQuery, String bearer) {
        if (pathAndQuery == null || !pathAndQuery.startsWith("/")) {
            throw new IllegalArgumentException("Path must start with /.");
        }
        HttpGet request;
        try {
            request = new HttpGet(URI.create(site.origin() + pathAndQuery));
        } catch (IllegalArgumentException malformed) {
            throw new TransportFailure("MALFORMED_REQUEST");
        }
        request.setHeader(HttpHeaders.ACCEPT, "application/json");
        if (bearer != null) {
            request.setHeader(HttpHeaders.AUTHORIZATION, "Bearer " + bearer);
        }
        try (var response = http.executeOpen(null, request, null)) {
            int status = response.getCode();
            Long retryAfter = retryAfter(response.getFirstHeader(HttpHeaders.RETRY_AFTER));
            if (response.getEntity() == null) {
                return new Response(status, new byte[0], retryAfter);
            }
            try (InputStream body = response.getEntity().getContent()) {
                byte[] bytes = body.readNBytes((int) Math.min(Integer.MAX_VALUE - 1, maxResponseBytes + 1));
                if (bytes.length > maxResponseBytes) {
                    request.cancel();
                    throw new TransportFailure("RESPONSE_TOO_LARGE");
                }
                return new Response(status, bytes, retryAfter);
            }
        } catch (UnknownHostException blocked) {
            throw new TransportFailure("HOST_NOT_ALLOWED_OR_UNRESOLVED");
        } catch (IOException unavailable) {
            throw new TransportFailure("NETWORK");
        }
    }

    private static Long retryAfter(Header header) {
        if (header == null) {
            return null;
        }
        try {
            long seconds = Long.parseLong(header.getValue().trim());
            return seconds >= 0 ? seconds : null;
        } catch (NumberFormatException notSeconds) {
            return null;
        }
    }

    @Override
    public void close() throws IOException {
        http.close();
    }

    /** Resolves only trusted hosts, and only to public addresses; the returned addresses are the ones connected to. */
    static final class PolicyDnsResolver implements DnsResolver {

        interface Lookup {
            InetAddress[] resolve(String host) throws UnknownHostException;
        }

        private final List<String> trustedSuffixes;
        private final Lookup lookup;

        PolicyDnsResolver(List<String> trustedSuffixes, Lookup lookup) {
            this.trustedSuffixes = List.copyOf(trustedSuffixes);
            this.lookup = lookup;
        }

        @Override
        public InetAddress[] resolve(String host) throws UnknownHostException {
            String name = canonical(host);
            InetAddress[] addresses = lookup.resolve(name);
            if (addresses == null || addresses.length == 0) {
                throw new UnknownHostException("No address");
            }
            for (InetAddress address : addresses) {
                if (!PublicAddresses.isPublic(address)) {
                    // One non-public answer refuses the whole name: no mixing of public and internal targets.
                    throw new UnknownHostException("Blocked upstream address");
                }
            }
            return addresses;
        }

        @Override
        public String resolveCanonicalHostname(String host) throws UnknownHostException {
            return canonical(host);
        }

        private String canonical(String host) throws UnknownHostException {
            String name = host == null ? "" : host.toLowerCase(Locale.ROOT);
            if (!new NightscoutSite(name).isTrusted(trustedSuffixes)) {
                throw new UnknownHostException("Untrusted upstream host");
            }
            return name;
        }
    }
}
