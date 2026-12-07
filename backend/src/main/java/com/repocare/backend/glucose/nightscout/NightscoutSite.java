package com.repocare.backend.glucose.nightscout;

import com.repocare.backend.glucose.nightscout.NightscoutException.Kind;
import java.net.URI;
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * A validated Nightscout site: the lower-case DNS host of an HTTPS origin on the trusted list. Nothing else of the
 * user's input is kept, so no path, query, fragment, port or credential can reach an upstream request.
 */
public record NightscoutSite(String host) {

    private static final Pattern DNS_NAME = Pattern.compile(
            "(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z][a-z0-9-]{1,62}");
    private static final int MAX_INPUT = 300;

    /**
     * Validates user input. Rejected: anything but {@code https}, user info (credentials in the URL), a query,
     * fragment or path other than {@code /}, a port other than 443, IP literals, non-ASCII or malformed hosts
     * ({@link Kind#INVALID_SITE_URL}), and hosts outside {@code trustedSuffixes} ({@link Kind#SITE_NOT_ALLOWED}).
     */
    public static NightscoutSite parse(String input, List<String> trustedSuffixes) {
        if (input == null || input.isBlank() || input.length() > MAX_INPUT) {
            throw new NightscoutException(Kind.INVALID_SITE_URL);
        }
        URI uri;
        try {
            uri = new URI(input.strip());
        } catch (URISyntaxException malformed) {
            throw new NightscoutException(Kind.INVALID_SITE_URL);
        }
        String path = uri.getRawPath();
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawUserInfo() != null || uri.getRawQuery() != null
                || uri.getRawFragment() != null || (path != null && !path.isEmpty() && !"/".equals(path))
                || (uri.getPort() != -1 && uri.getPort() != 443) || uri.getHost() == null) {
            throw new NightscoutException(Kind.INVALID_SITE_URL);
        }
        String host = uri.getHost().toLowerCase(Locale.ROOT);
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        if (!DNS_NAME.matcher(host).matches()) {
            // Also rejects IPv4/IPv6 literals: the last label must start with a letter.
            throw new NightscoutException(Kind.INVALID_SITE_URL);
        }
        NightscoutSite site = new NightscoutSite(host);
        if (!site.isTrusted(trustedSuffixes)) {
            throw new NightscoutException(Kind.SITE_NOT_ALLOWED);
        }
        return site;
    }

    /** The host equals a trusted suffix or is a subdomain of one ({@code evilnightscoutpro.com} is not). */
    public boolean isTrusted(List<String> trustedSuffixes) {
        return trustedSuffixes.stream().anyMatch(suffix -> host.equals(suffix) || host.endsWith("." + suffix));
    }

    /** {@code https://host} */
    public String origin() {
        return "https://" + host;
    }

    /**
     * The canonical {@code GlucoseSource} connection id of this site: a different site is a different source, so data
     * of two sites is never merged. Deterministic, so reconnecting to the same site continues the same records.
     */
    public String connectionId() {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(host.getBytes(StandardCharsets.UTF_8));
            return "site-" + HexFormat.of().formatHex(digest, 0, 8);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
