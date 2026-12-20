package com.glowandwick.checkout;

import static com.glowandwick.checkout.CheckoutModels.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.glowandwick.cart.Carts;
import com.glowandwick.order.OrderStore;
import com.glowandwick.security.Owner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class ShoppingApi {
    private final Owner owner;
    private final CheckoutOperations checkout;
    private final Carts carts;
    private final OrderStore orders;
    private final ObjectMapper mapper;

    public ShoppingApi(Owner owner, CheckoutOperations checkout, Carts carts, OrderStore orders, ObjectMapper mapper) {
        this.owner = owner;
        this.checkout = checkout;
        this.carts = carts;
        this.orders = orders;
        this.mapper = mapper;
    }

    record Add(@Positive long variantId, @Min(1) @Max(99) int quantity, @Size(max = 60) String inscription) {}

    record Quantity(@Min(1) @Max(99) int quantity) {}

    record Estimate(@Size(max = 32) String couponCode, String deliveryMethod, boolean giftWrap) {}

    @GetMapping("/cart")
    Object cart(
            @RequestParam(defaultValue = "") String couponCode,
            @RequestParam(defaultValue = "STANDARD") String deliveryMethod,
            @RequestParam(defaultValue = "false") boolean giftWrap) {
        Map<String, Object> view = mapper.convertValue(
                checkout.quote(owner.key(), couponCode, deliveryMethod, giftWrap),
                new com.fasterxml.jackson.core.type.TypeReference<>() {});
        view.put("items", carts.lines(owner.key()));
        return view;
    }

    @PostMapping("/cart/items")
    void add(@Valid @RequestBody Add a) {
        carts.set(owner.key(), a.variantId, a.quantity, true, a.inscription);
    }

    @PutMapping("/cart/items/{id}")
    void quantity(@PathVariable long id, @Valid @RequestBody Quantity q) {
        carts.set(owner.key(), id, q.quantity, false);
    }

    @DeleteMapping("/cart/items/{id}")
    void remove(@PathVariable long id) {
        carts.remove(owner.key(), id);
    }

    @PutMapping("/cart/lines/{line}")
    void changeLine(@PathVariable long line, @Valid @RequestBody Quantity q) {
        carts.updateLine(owner.key(), line, q.quantity);
    }

    @DeleteMapping("/cart/lines/{line}")
    void deleteLine(@PathVariable long line) {
        carts.removeLine(owner.key(), line);
    }

    @PostMapping("/cart/merge")
    void merge() {
        owner.required();
        carts.merge(owner.guest(), owner.key());
    }

    @PostMapping({"/checkout/validate-coupon", "/checkout/quote"})
    Object estimate(@Valid @RequestBody Estimate e) {
        return checkout.quote(
                owner.key(), e.couponCode, e.deliveryMethod == null ? "STANDARD" : e.deliveryMethod, e.giftWrap);
    }

    @GetMapping("/checkout/options")
    Object options() {
        return checkout.options();
    }

    @PostMapping({"/checkout", "/orders"})
    Object submit(@RequestHeader("Idempotency-Key") UUID key, @Valid @RequestBody Checkout input) {
        return checkout.checkout(owner.key(), owner.userId(), key, input);
    }

    @GetMapping("/orders")
    Object history(@RequestParam(defaultValue = "0") int page) {
        return orders.list(owner.key(), "", "", page, 20);
    }

    @GetMapping("/orders/{id}")
    Object order(@PathVariable UUID id) {
        return orders.find(id, owner.key());
    }
}
