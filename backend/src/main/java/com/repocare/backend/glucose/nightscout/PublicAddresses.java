package com.repocare.backend.glucose.nightscout;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;

/**
 * Whether an address is a public, globally routable unicast address. Everything else (loopback, private, link-local,
 * carrier-grade NAT, documentation, benchmarking, multicast, reserved, and IPv6 outside global unicast or in special
 * global blocks such as Teredo and 6to4) is refused, so a Nightscout host name can never be used to reach internal
 * services (SSRF), including through a DNS answer that changes between checks (rebinding).
 */
final class PublicAddresses {

    private PublicAddresses() {
    }

    static boolean isPublic(InetAddress address) {
        if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
                || address.isSiteLocalAddress() || address.isMulticastAddress()) {
            return false;
        }
        byte[] ip = address.getAddress();
        if (address instanceof Inet4Address) {
            return isPublicV4(ip);
        }
        if (address instanceof Inet6Address) {
            return isPublicV6(ip);
        }
        return false;
    }

    private static boolean isPublicV4(byte[] ip) {
        int a = Byte.toUnsignedInt(ip[0]);
        int b = Byte.toUnsignedInt(ip[1]);
        int c = Byte.toUnsignedInt(ip[2]);
        if (a == 0 || a == 10 || a == 127 || a >= 224) {
            return false;                                       // this network, private, loopback, multicast, reserved
        }
        if (a == 100 && b >= 64 && b <= 127) {
            return false;                                       // carrier-grade NAT 100.64.0.0/10
        }
        if (a == 169 && b == 254 || a == 172 && b >= 16 && b <= 31 || a == 192 && b == 168) {
            return false;                                       // link-local, private
        }
        if (a == 192 && b == 0 && (c == 0 || c == 2) || a == 192 && b == 88 && c == 99) {
            return false;                                       // IETF assignments, TEST-NET-1, 6to4 relay
        }
        if (a == 198 && (b == 18 || b == 19) || a == 198 && b == 51 && c == 100 || a == 203 && b == 0 && c == 113) {
            return false;                                       // benchmarking, TEST-NET-2, TEST-NET-3
        }
        return true;
    }

    private static boolean isPublicV6(byte[] ip) {
        int a = Byte.toUnsignedInt(ip[0]);
        int b = Byte.toUnsignedInt(ip[1]);
        int c = Byte.toUnsignedInt(ip[2]);
        int d = Byte.toUnsignedInt(ip[3]);
        if ((a & 0xe0) != 0x20) {
            return false;                                       // only global unicast 2000::/3
        }
        if (a == 0x20 && b == 0x01 && c < 0x02) {
            return false;                                       // 2001::/23 IETF protocol assignments (incl. Teredo)
        }
        if (a == 0x20 && b == 0x01 && c == 0x0d && d == 0xb8) {
            return false;                                       // 2001:db8::/32 documentation
        }
        if (a == 0x20 && b == 0x02) {
            return false;                                       // 2002::/16 6to4 (embeds arbitrary IPv4)
        }
        return !(a == 0x3f && b == 0xff);                       // 3fff::/20 documentation
    }
}
