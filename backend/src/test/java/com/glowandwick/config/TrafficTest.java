package com.glowandwick.config;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TrafficTest {
    @Test
    void sessionRefreshHasAHigherBudgetThanCredentialEndpoints() {
        assertEquals(300, Traffic.limit("/api/v1/auth/refresh"));
        assertEquals(25, Traffic.limit("/api/v1/auth/login"));
        assertEquals(25, Traffic.limit("/api/v1/auth/register"));
        assertEquals(25, Traffic.limit("/api/v1/auth/forgot-password"));
        assertEquals(25, Traffic.limit("/api/v1/checkout"));
    }
}
