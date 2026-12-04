package de.vantrex.skysens.backend.common.ratelimit;

import java.net.Inet6Address;
import java.net.InetAddress;
import java.util.HexFormat;

/** Client address helpers for rate limiting. The address is always the TCP peer, never a forwarded header. */
public final class ClientAddresses {

    private ClientAddresses() {
    }

    /**
     * The key a per-IP rate limit counts under: the IPv4 address as is, and for IPv6 its /64 prefix, because one client
     * usually holds a whole /64 and could otherwise rotate addresses to get fresh buckets. IPv4-mapped IPv6 addresses
     * count as IPv4. Anything that isn't an IP literal is used unchanged.
     */
    public static String rateLimitKey(String remoteAddr) {
        if (remoteAddr == null || remoteAddr.isEmpty()) {
            return "unknown";
        }
        InetAddress address;
        try {
            address = InetAddress.ofLiteral(remoteAddr);
        } catch (IllegalArgumentException e) {
            return remoteAddr;
        }
        if (address instanceof Inet6Address) {
            byte[] bytes = address.getAddress();
            return HexFormat.of().formatHex(bytes, 0, 8) + "::/64";
        }
        return address.getHostAddress();
    }
}
