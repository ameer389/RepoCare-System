package com.repocare.backend.glucose.nightscout;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.repocare.backend.glucose.nightscout.NightscoutException.Kind;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** URL validation, the trusted-host policy and the public-address / DNS policy (SSRF and rebinding defences). */
class NightscoutSecurityTests {

    private static final List<String> TRUSTED = List.of("nightscoutpro.com");

    private static Kind kindOf(String url) {
        try {
            NightscoutSite.parse(url, TRUSTED);
            return null;
        } catch (NightscoutException failure) {
            return failure.kind();
        }
    }

    @Nested
    class SiteUrls {

        @Test
        void acceptsTrustedHttpsOriginsAndNormalizesThem() {
            assertThat(NightscoutSite.parse("https://My-Site.NightscoutPro.com/", TRUSTED).host())
                    .isEqualTo("my-site.nightscoutpro.com");
            assertThat(NightscoutSite.parse("https://a.eu.nightscoutpro.com:443", TRUSTED).host())
                    .isEqualTo("a.eu.nightscoutpro.com");
            assertThat(NightscoutSite.parse("  https://site.nightscoutpro.com.  ", TRUSTED).host())
                    .isEqualTo("site.nightscoutpro.com");
        }

        @Test
        void rejectsEverythingThatIsNotAPlainHttpsOrigin() {
            for (String url : new String[] {
                    "http://site.nightscoutpro.com",                       // not HTTPS
                    "https://user:secret@site.nightscoutpro.com",          // credentials in the URL
                    "https://site.nightscoutpro.com/api/v1",               // path
                    "https://site.nightscoutpro.com/?token=abc",           // query (token-bearing link)
                    "https://site.nightscoutpro.com/#x",                   // fragment
                    "https://site.nightscoutpro.com:8443",                 // unexpected port
                    "https://127.0.0.1",                                   // IP literal
                    "https://[::1]",                                       // IPv6 literal
                    "https://2130706433",                                  // decimal IP
                    "https://sïte.nightscoutpro.com",                      // non-ASCII host
                    "ftp://site.nightscoutpro.com", "site.nightscoutpro.com", "", "https://"}) {
                assertThat(kindOf(url)).as(url).isEqualTo(Kind.INVALID_SITE_URL);
            }
        }

        @Test
        void onlyTrustedHostsAndTheirSubdomainsAreAllowed() {
            assertThat(kindOf("https://evil.example.com")).isEqualTo(Kind.SITE_NOT_ALLOWED);
            assertThat(kindOf("https://evilnightscoutpro.com")).isEqualTo(Kind.SITE_NOT_ALLOWED);
            assertThat(kindOf("https://nightscoutpro.com.evil.com")).isEqualTo(Kind.SITE_NOT_ALLOWED);
            assertThat(kindOf("https://nightscoutpro.com")).isNull();
        }

        @Test
        void eachSiteIsItsOwnStableSource() {
            NightscoutSite a = new NightscoutSite("a.nightscoutpro.com");
            assertThat(a.connectionId()).isEqualTo(new NightscoutSite("a.nightscoutpro.com").connectionId())
                    .isNotEqualTo(new NightscoutSite("b.nightscoutpro.com").connectionId())
                    .matches("site-[0-9a-f]{16}");
        }
    }

    @Nested
    class Addresses {

        private boolean isPublic(String address) throws UnknownHostException {
            return PublicAddresses.isPublic(InetAddress.getByName(address));
        }

        @Test
        void internalAndSpecialAddressesAreRefused() throws UnknownHostException {
            for (String address : new String[] {"127.0.0.1", "10.0.0.5", "172.16.3.4", "192.168.1.1",
                    "169.254.169.254", "100.64.0.1", "0.0.0.0", "224.0.0.1", "255.255.255.255", "192.0.2.1",
                    "198.18.0.1", "203.0.113.9", "::1", "fe80::1", "fc00::1", "fd12:3456::1", "2001:db8::1",
                    "2002:a00:1::1", "2001::1", "::ffff:10.0.0.1", "ff02::1"}) {
                assertThat(isPublic(address)).as(address).isFalse();
            }
        }

        @Test
        void publicAddressesAreAllowed() throws UnknownHostException {
            assertThat(isPublic("8.8.8.8")).isTrue();
            assertThat(isPublic("104.16.1.1")).isTrue();
            assertThat(isPublic("2606:4700::1111")).isTrue();
        }

        @Test
        void theResolverRefusesUntrustedNamesAndAnyNonPublicAnswer() throws Exception {
            InetAddress publicIp = InetAddress.getByName("104.16.1.1");
            InetAddress metadata = InetAddress.getByName("169.254.169.254");
            ApacheNightscoutTransport.PolicyDnsResolver resolver = new ApacheNightscoutTransport.PolicyDnsResolver(
                    TRUSTED, host -> host.startsWith("rebind") ? new InetAddress[] {publicIp, metadata}
                            : host.startsWith("internal") ? new InetAddress[] {metadata}
                            : new InetAddress[] {publicIp});

            assertThat(resolver.resolve("site.nightscoutpro.com")).containsExactly(publicIp);
            assertThatThrownBy(() -> resolver.resolve("internal.nightscoutpro.com"))
                    .isInstanceOf(UnknownHostException.class);
            // A rebinding answer that mixes a public and an internal address is refused as a whole.
            assertThatThrownBy(() -> resolver.resolve("rebind.nightscoutpro.com"))
                    .isInstanceOf(UnknownHostException.class);
            assertThatThrownBy(() -> resolver.resolve("evil.example.com")).isInstanceOf(UnknownHostException.class);
            assertThatThrownBy(() -> resolver.resolveCanonicalHostname("evil.example.com"))
                    .isInstanceOf(UnknownHostException.class);
        }
    }
}
