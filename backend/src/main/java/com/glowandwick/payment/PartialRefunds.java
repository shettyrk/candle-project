package com.glowandwick.payment;

import static org.springframework.http.HttpStatus.*;

import com.glowandwick.order.OrderStore;
import com.glowandwick.security.Owner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin/orders/{orderId}/partial-refunds")
@Transactional
class PartialRefunds {
    private final JdbcTemplate db;
    private final OrderStore orders;
    private final Razorpay gateway;
    private final Owner owner;

    PartialRefunds(JdbcTemplate db, OrderStore orders, Razorpay gateway, Owner owner) {
        this.db = db;
        this.orders = orders;
        this.gateway = gateway;
        this.owner = owner;
    }

    record Claim(
            @Positive @Digits(integer = 10, fraction = 2) @NotNull BigDecimal amount,
            @Size(max = 500) @NotBlank String reason) {}

    @PostMapping
    Object request(
            @PathVariable UUID orderId, @RequestHeader("Idempotency-Key") UUID key, @Valid @RequestBody Claim claim) {
        var order = orders.lock(orderId, null);
        var prior = db.queryForList("select order_id,amount,reason from partial_refunds where id=?", key);
        if (!prior.isEmpty()) {
            var p = prior.getFirst();
            if (!orderId.equals(p.get("order_id"))
                    || claim.amount.compareTo((BigDecimal) p.get("amount")) != 0
                    || !claim.reason.equals(p.get("reason")))
                throw new ResponseStatusException(CONFLICT, "Refund request key already used");
            return Map.of("id", key);
        }
        if (!"DELIVERED".equals(order.get("status")) || !"RAZORPAY".equals(order.get("payment_method")))
            throw new ResponseStatusException(CONFLICT, "Partial refunds require a delivered online order");
        var available = db.queryForObject(
                "select amount-coalesce((select sum(amount) from partial_refunds where order_id=? and status<>'FAILED'),0) from payments where order_id=? and status='CAPTURED'",
                BigDecimal.class,
                orderId,
                orderId);
        if (claim.amount.compareTo(available) >= 0)
            throw new ResponseStatusException(CONFLICT, "Use the full refund workflow for the remaining balance");
        db.update(
                "insert into partial_refunds(id,order_id,amount,reason,actor_id) values(?,?,?,?,?)",
                key,
                orderId,
                claim.amount,
                claim.reason,
                owner.required());
        return Map.of("id", key);
    }

    @PostMapping("/{id}/submit")
    void submit(@PathVariable UUID orderId, @PathVariable UUID id) {
        orders.lock(orderId, null);
        var r = db.queryForMap(
                "select pr.amount,pr.status,p.gateway_payment_id from partial_refunds pr join payments p using(order_id) where pr.id=? and pr.order_id=? and p.status='CAPTURED'",
                id,
                orderId);
        if (!"REQUESTED".equals(r.get("status"))) return;
        String payment = (String) r.get("gateway_payment_id");
        long paise = ((BigDecimal) r.get("amount")).movePointRight(2).longValueExact();
        var response = gateway.refund(payment, id, paise);
        if (!response.path("id").asText().matches("rfnd_[a-zA-Z0-9]+")
                || !payment.equals(response.path("payment_id").asText())
                || response.path("amount").asLong(-1) != paise)
            throw new ResponseStatusException(BAD_GATEWAY, "Refund reference requires reconciliation");
        db.update(
                "update partial_refunds set gateway_id=?,status='SUBMITTED',updated_at=now() where id=?",
                response.path("id").asText(),
                id);
    }
}
