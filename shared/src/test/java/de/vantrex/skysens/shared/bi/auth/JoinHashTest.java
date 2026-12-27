package de.vantrex.skysens.shared.bi.auth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

import java.util.Set;

class JoinHashTest {

    // Expected values computed outside the code:
    // printf 'skysens-bi-v1|http://localhost:8080|0123456789abcdef0123456789abcdef' | sha1sum
    private static final String LOCAL_NONCE = "0123456789abcdef0123456789abcdef";
    private static final String LOCAL_HASH = "10e483fdf5eff3260faaa38c2875833880f0211f";
    // printf 'skysens-bi-v1|https://bi.example.com|ffeeddccbbaa99887766554433221100' | sha1sum
    private static final String REMOTE_NONCE = "ffeeddccbbaa99887766554433221100";
    private static final String REMOTE_HASH = "747d7c954034dc740ac2b1f4f9326c96e4c9b57b";

    @Test
    void knownVectors() {
        assertEquals(LOCAL_HASH, JoinHash.of("http://localhost:8080", LOCAL_NONCE));
        assertEquals(REMOTE_HASH, JoinHash.of("https://bi.example.com", REMOTE_NONCE));
    }

    @Test
    void originIsNormalisedBeforeHashing() {
        assertEquals(LOCAL_HASH, JoinHash.of("HTTP://LocalHost:8080/", LOCAL_NONCE));
        assertEquals(LOCAL_HASH, JoinHash.of("  http://localhost:8080/some/path?q=1#x ", LOCAL_NONCE));
        assertEquals(REMOTE_HASH, JoinHash.of("https://bi.example.com:443/", REMOTE_NONCE));
    }

    @Test
    void normaliseOrigin() {
        assertEquals("http://localhost:8080", JoinHash.normaliseOrigin("http://localhost:8080"));
        assertEquals("http://localhost:8080", JoinHash.normaliseOrigin("http://LOCALHOST:8080///"));
        assertEquals("http://example.com", JoinHash.normaliseOrigin("http://example.com:80"));
        assertEquals("https://example.com", JoinHash.normaliseOrigin("https://example.com:443/x"));
        assertEquals("http://example.com:443", JoinHash.normaliseOrigin("http://example.com:443"));
        assertEquals("https://example.com:8443", JoinHash.normaliseOrigin("https://example.com:8443"));
        assertEquals("http://[::1]:8080", JoinHash.normaliseOrigin("http://[::1]:8080/"));
    }

    @Test
    void differentOriginsGiveDifferentHashes() {
        String a = JoinHash.of("http://localhost:8080", LOCAL_NONCE);
        String b = JoinHash.of("http://localhost:8081", LOCAL_NONCE);
        String c = JoinHash.of("https://localhost:8080", LOCAL_NONCE);
        assertEquals(3, Set.of(a, b, c).size());
    }

    @Test
    void rejectsInvalidInput() {
        assertThrows(IllegalArgumentException.class, () -> JoinHash.of("http://localhost:8080", ""));
        assertThrows(IllegalArgumentException.class, () -> JoinHash.of("http://localhost:8080", null));
        assertThrows(IllegalArgumentException.class, () -> JoinHash.normaliseOrigin(null));
        assertThrows(IllegalArgumentException.class, () -> JoinHash.normaliseOrigin(" "));
        assertThrows(IllegalArgumentException.class, () -> JoinHash.normaliseOrigin("localhost:8080"));
        assertThrows(IllegalArgumentException.class, () -> JoinHash.normaliseOrigin("ftp://example.com"));
        assertThrows(IllegalArgumentException.class, () -> JoinHash.normaliseOrigin("http://user:pw@example.com"));
        assertThrows(IllegalArgumentException.class, () -> JoinHash.normaliseOrigin("http:///nohost"));
    }
}
