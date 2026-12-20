package com.glowandwick.shipping;

import java.util.UUID;

public interface ShippingProvider {
    record Serviceability(boolean serviceable, String message) {}

    Serviceability check(String pin);

    void ship(UUID order, String courier, String reference, String url);
}
