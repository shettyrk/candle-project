package com.glowandwick.checkout;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.glowandwick.cart.Carts;
import com.glowandwick.payment.Razorpay;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.*;

class PricingTest {
    @Test
    void usesDatabasePriceAndRoundsTax() {
        var db = mock(JdbcTemplate.class);
        var carts = mock(Carts.class);
        var service = new CheckoutService(
                db,
                carts,
                null,
                null,
                mock(Razorpay.class),
                null,
                mock(com.glowandwick.shipping.ShippingProvider.class));
        when(carts.lines("g")).thenReturn(List.of(Map.of("price", new BigDecimal("333.33"), "quantity", 3)));
        when(db.queryForObject(anyString(), org.mockito.ArgumentMatchers.<RowMapper<CheckoutModels.Options>>any()))
                .thenReturn(new CheckoutModels.Options(
                        true,
                        false,
                        new BigDecimal("1000"),
                        new BigDecimal("79"),
                        new BigDecimal("149"),
                        new BigDecimal("5")));
        var quote = service.quote("g", null, "STANDARD");
        assertEquals(new BigDecimal("999.99"), quote.subtotal());
        assertEquals(new BigDecimal("50.00"), quote.tax());
        assertEquals(new BigDecimal("1128.99"), quote.total());
        when(db.queryForObject(anyString(), org.mockito.ArgumentMatchers.<RowMapper<CheckoutModels.Options>>any()))
                .thenReturn(new CheckoutModels.Options(
                        true,
                        false,
                        new BigDecimal("1000"),
                        new BigDecimal("79"),
                        new BigDecimal("149"),
                        new BigDecimal("5"),
                        new BigDecimal("40.00")));
        var gift = service.quote("g", null, "STANDARD", true);
        assertEquals(new BigDecimal("40.00"), gift.giftWrapFee());
        assertEquals(new BigDecimal("52.00"), gift.tax());
        assertEquals(new BigDecimal("1170.99"), gift.total());
    }
}
