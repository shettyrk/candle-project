package com.glowandwick.payment;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class SignatureTest {
    private static final byte[] TEXT = "The quick brown fox jumps over the lazy dog".getBytes(StandardCharsets.UTF_8);
    private static final String TAG = "f7bc83f430538424b13298e6aa6fb143ef4d59a14946175997479dbc2d1a3cd8";

    @Test
    void acceptsKnownHmacVector() {
        assertDoesNotThrow(() -> Razorpay.verify("key", TEXT, TAG));
    }

    @Test
    void rejectsAlteredPayload() {
        assertThrows(ResponseStatusException.class, () -> Razorpay.verify("key", new byte[] {0}, TAG));
    }

    @Test
    void rejectsMissingSignature() {
        assertThrows(ResponseStatusException.class, () -> Razorpay.verify("key", TEXT, null));
    }

    @Test
    void unconfiguredGatewayRefusesOrders() {
        assertThrows(ResponseStatusException.class, () -> new Razorpay("", "", "")
                .createOrder(java.util.UUID.randomUUID(), 100));
    }
}
