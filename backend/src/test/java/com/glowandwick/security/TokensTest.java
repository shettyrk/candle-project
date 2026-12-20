package com.glowandwick.security;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class TokensTest {
    @Test
    void tokenBindsUserAndSessionVersion() throws Exception {
        var tokens = new Tokens("a".repeat(32));
        var claims = tokens.verify(tokens.access(7, 3));
        assertEquals("7", claims.getSubject());
        assertEquals(3, claims.getIntegerClaim("v"));
        assertEquals(
                900000,
                claims.getExpirationTime().getTime() - claims.getIssueTime().getTime());
    }

    @Test
    void rejectsDifferentKey() {
        var token = new Tokens("b".repeat(32)).access(1, 0);
        assertThrows(Exception.class, () -> new Tokens("a".repeat(32)).verify(token));
    }

    @Test
    void rejectsShortKey() {
        assertThrows(IllegalArgumentException.class, () -> new Tokens("short"));
    }
}
