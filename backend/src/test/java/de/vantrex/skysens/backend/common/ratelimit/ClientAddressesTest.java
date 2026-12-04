package de.vantrex.skysens.backend.common.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ClientAddressesTest {

    @Test
    void ipv4IsKeptAsIs() {
        assertThat(ClientAddresses.rateLimitKey("203.0.113.7")).isEqualTo("203.0.113.7");
        assertThat(ClientAddresses.rateLimitKey("203.0.113.8")).isNotEqualTo(ClientAddresses.rateLimitKey("203.0.113.7"));
    }

    @Test
    void ipv4MappedIpv6CountsAsIpv4() {
        assertThat(ClientAddresses.rateLimitKey("::ffff:203.0.113.7")).isEqualTo("203.0.113.7");
    }

    @Test
    void ipv6IsKeyedBySlash64() {
        String key = ClientAddresses.rateLimitKey("2001:db8:aaaa:1::1");
        assertThat(key).isEqualTo("20010db8aaaa0001::/64");
        assertThat(ClientAddresses.rateLimitKey("2001:db8:aaaa:1:ffff:ffff:ffff:ffff")).isEqualTo(key);
        assertThat(ClientAddresses.rateLimitKey("2001:0DB8:AAAA:0001:0:0:0:2")).isEqualTo(key);
        assertThat(ClientAddresses.rateLimitKey("2001:db8:aaaa:2::1")).isNotEqualTo(key);
        assertThat(ClientAddresses.rateLimitKey("::1")).isEqualTo("0000000000000000::/64");
    }

    @Test
    void nonLiteralsAreUsedUnchanged() {
        assertThat(ClientAddresses.rateLimitKey("localhost")).isEqualTo("localhost");
        assertThat(ClientAddresses.rateLimitKey("")).isEqualTo("unknown");
        assertThat(ClientAddresses.rateLimitKey(null)).isEqualTo("unknown");
    }
}
