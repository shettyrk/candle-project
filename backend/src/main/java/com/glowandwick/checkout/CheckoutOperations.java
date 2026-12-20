package com.glowandwick.checkout;

import com.glowandwick.checkout.CheckoutModels.Checkout;
import com.glowandwick.checkout.CheckoutModels.Options;
import com.glowandwick.checkout.CheckoutModels.Quote;
import java.util.Map;
import java.util.UUID;

public interface CheckoutOperations {
    Options options();

    Quote quote(String ownerKey, String couponCode, String deliveryMethod);

    Quote quote(String ownerKey, String couponCode, String deliveryMethod, boolean giftWrap);

    Map<String, Object> checkout(String ownerKey, Long userId, UUID idempotencyKey, Checkout input);
}
