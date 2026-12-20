package com.glowandwick.checkout;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;

public final class CheckoutModels {
    private CheckoutModels() {}

    public record Address(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 200) String line1,
            @Size(max = 200) String line2,
            @NotBlank @Size(max = 100) String city,
            @NotBlank @Size(max = 100) String state,
            @NotNull @Pattern(regexp = "[1-9][0-9]{5}") String pin,
            @NotNull @Pattern(regexp = "(?:\\+91[ -]?)?[6-9][0-9]{9}") String phone) {}

    public record Checkout(
            @Email @NotBlank @Size(max = 254) String email,
            @NotNull @Valid Address shippingAddress,
            @Valid Address billingAddress,
            @NotNull @Pattern(regexp = "STANDARD|EXPRESS") String deliveryMethod,
            @NotNull @Pattern(regexp = "COD|RAZORPAY") String paymentMethod,
            @Size(max = 32) String couponCode,
            @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_DEFAULT)
                    boolean giftWrap,
            @Size(max = 300)
                    @com.fasterxml.jackson.annotation.JsonInclude(
                            com.fasterxml.jackson.annotation.JsonInclude.Include.NON_EMPTY)
                    String giftMessage) {
        public Checkout(
                String email,
                Address shippingAddress,
                Address billingAddress,
                String deliveryMethod,
                String paymentMethod,
                String couponCode) {
            this(email, shippingAddress, billingAddress, deliveryMethod, paymentMethod, couponCode, false, null);
        }
    }

    public record Quote(
            BigDecimal subtotal,
            BigDecimal discount,
            BigDecimal shipping,
            BigDecimal tax,
            BigDecimal total,
            String currency,
            BigDecimal giftWrapFee) {}

    public record Options(
            boolean codEnabled,
            boolean onlineEnabled,
            @NotNull @PositiveOrZero BigDecimal freeShippingThreshold,
            @NotNull @PositiveOrZero BigDecimal standardFee,
            @NotNull @PositiveOrZero BigDecimal expressFee,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal taxRate,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal giftWrapFee) {
        public Options(
                boolean codEnabled,
                boolean onlineEnabled,
                BigDecimal freeShippingThreshold,
                BigDecimal standardFee,
                BigDecimal expressFee,
                BigDecimal taxRate) {
            this(codEnabled, onlineEnabled, freeShippingThreshold, standardFee, expressFee, taxRate, BigDecimal.ZERO);
        }
    }

    public record Line(
            long variantId,
            long categoryId,
            String name,
            String variantName,
            int quantity,
            BigDecimal price,
            boolean active) {
        public BigDecimal amount() {
            return price.multiply(BigDecimal.valueOf(quantity));
        }
    }
}
