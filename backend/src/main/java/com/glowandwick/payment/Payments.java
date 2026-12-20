package com.glowandwick.payment;

import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.databind.*;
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
@RequestMapping("/api/v1/payments")
@Transactional
public class Payments {
    private final JdbcTemplate db;
    private final Razorpay gateway;
    private final Owner owner;
    private final OrderStore orders;
    private final ObjectMapper json;
    private final com.glowandwick.inventory.ReservationService inventory;

    public Payments(
            JdbcTemplate db,
            Razorpay gateway,
            Owner owner,
            OrderStore orders,
            ObjectMapper json,
            com.glowandwick.inventory.ReservationService inventory) {
        this.db = db;
        this.gateway = gateway;
        this.owner = owner;
        this.orders = orders;
        this.json = json;
        this.inventory = inventory;
    }

    record Request(@NotNull UUID orderId) {}

    record Verify(
            @NotNull UUID orderId,
            @Pattern(regexp = "pay_[a-zA-Z0-9]+") @NotBlank String razorpay_payment_id,
            @NotBlank String razorpay_signature) {}

    @PostMapping("/create-order")
    Object create(@Valid @RequestBody Request request) {
        var id = request.orderId;
        var o = orders.lock(id, owner.key());
        if (!"PAYMENT_PENDING".equals(o.get("status"))
                || ((java.sql.Timestamp) o.get("expires_at")).toInstant().isBefore(java.time.Instant.now()))
            throw new ResponseStatusException(CONFLICT, "Order is no longer awaiting payment");
        long amount = ((BigDecimal) o.get("total")).movePointRight(2).longValueExact();
        var existing = db.queryForList("select gateway_order_id from payments where order_id=?", String.class, id);
        String remote;
        if (existing.isEmpty()) {
            remote = gateway.createOrder(id, amount);
            db.update(
                    "insert into payments(order_id,gateway_order_id,amount,currency) values (?,?,?,'INR')",
                    id,
                    remote,
                    o.get("total"));
        } else remote = existing.getFirst();
        return Map.of("key", gateway.key(), "amount", amount, "currency", "INR", "gatewayOrderId", remote);
    }

    @PostMapping("/verify")
    Object verify(@Valid @RequestBody Verify r) {
        orders.lock(r.orderId, owner.key());
        String remote =
                db.queryForObject("select gateway_order_id from payments where order_id=?", String.class, r.orderId);
        gateway.verifyCheckout(remote, r.razorpay_payment_id, r.razorpay_signature);
        var p = gateway.payment(r.razorpay_payment_id);
        if (!remote.equals(p.path("order_id").asText())
                || !r.razorpay_payment_id.equals(p.path("id").asText()))
            throw new ResponseStatusException(CONFLICT, "Payment reference mismatch");
        if ("captured".equals(p.path("status").asText())) capture(p);
        return orders.find(r.orderId, owner.key());
    }

    @PostMapping("/webhook")
    void webhook(
            @RequestBody byte[] raw,
            @RequestHeader("X-Razorpay-Signature") String signature,
            @RequestHeader("X-Razorpay-Event-Id") String event)
            throws java.io.IOException {
        gateway.verifyWebhook(raw, signature);
        if (event.isBlank() || event.length() > 255) throw new ResponseStatusException(BAD_REQUEST);
        var body = json.readTree(raw);
        var payload = body.path("payload");
        if (db.update("insert into payment_events(event_id) values (?) on conflict do nothing", event) == 0) return;
        // The merchant account can also carry payments this store never created (payment links,
        // another site). Acknowledge those with 2xx: Razorpay retries failed deliveries and
        // disables a webhook that keeps failing, which would stop this store's own captures.
        switch (body.path("event").asText()) {
            case "payment.captured", "order.paid" -> {
                var entity = payload.path("payment").path("entity");
                if (ours("gateway_order_id", entity.path("order_id").asText())) capture(entity);
            }
            case "payment.failed" -> failed(payload.path("payment").path("entity"));
            case "refund.processed", "refund.failed" -> {
                var refund = payload.path("refund").path("entity");
                String ref = refund.path("id").asText(),
                        payment = refund.path("payment_id").asText();
                if (!ours("gateway_payment_id", payment)) break;
                long amount = refund.path("amount").asLong(-1);
                boolean processed = "refund.processed".equals(body.path("event").asText());
                var partial = db.queryForList(
                        "select r.order_id from partial_refunds r join payments p using(order_id) where r.gateway_id=? and p.gateway_payment_id=? and r.amount*100=?",
                        UUID.class,
                        ref,
                        payment,
                        amount);
                if (!partial.isEmpty()) {
                    orders.lock(partial.getFirst(), null);
                    db.update(
                            "update partial_refunds set status=?,updated_at=now() where gateway_id=? and status<>'PROCESSED'",
                            processed ? "PROCESSED" : "FAILED",
                            ref);
                    break;
                }
                var ids = db.queryForList(
                        "select r.order_id from refunds r join payments p using(order_id) where r.gateway_id=? and p.gateway_payment_id=? and r.amount*100=?",
                        UUID.class,
                        refund.path("id").asText(),
                        refund.path("payment_id").asText(),
                        refund.path("amount").asLong(-1));
                if (ids.isEmpty()) throw new ResponseStatusException(CONFLICT, "Refund reconciliation pending");
                var id = ids.getFirst();
                var order = orders.lock(id, null);
                if (!"REFUNDED".equals(order.get("status"))) {
                    db.update(
                            "update refunds set status=?,updated_at=now() where order_id=?",
                            processed ? "PROCESSED" : "FAILED",
                            id);
                    if (processed) orders.status(id, "REFUNDED");
                }
            }
            default -> {}
        }
    }

    private boolean ours(String column, String reference) {
        if (reference.isBlank()) return false;
        String sql =
                switch (column) {
                    case "gateway_order_id" -> "select exists(select 1 from payments where gateway_order_id=?)";
                    case "gateway_payment_id" -> "select exists(select 1 from payments where gateway_payment_id=?)";
                    default -> throw new IllegalArgumentException(column);
                };
        return Boolean.TRUE.equals(db.queryForObject(sql, Boolean.class, reference));
    }

    private void failed(JsonNode p) {
        if (!"failed".equals(p.path("status").asText()))
            throw new ResponseStatusException(BAD_REQUEST, "Invalid failed payment event");
        var rows = db.queryForList(
                "select id,order_id from payments where gateway_order_id=?",
                p.path("order_id").asText());
        if (rows.isEmpty()) return;
        var payment = rows.getFirst();
        orders.lock((UUID) payment.get("order_id"), null);
        db.update(
                "insert into payment_attempts(gateway_payment_id,payment_id,status) values (?,?,'FAILED') on conflict do nothing",
                p.path("id").asText(),
                payment.get("id"));
        db.update(
                "update payments set status='ATTEMPT_FAILED',updated_at=now() where id=? and status<>'CAPTURED'",
                payment.get("id"));
    }

    private void capture(JsonNode p) {
        String remote = p.path("order_id").asText();
        var payment = db.queryForMap("select * from payments where gateway_order_id=?", remote);
        UUID id = (UUID) payment.get("order_id");
        var order = orders.lock(id, null);
        if (!"captured".equals(p.path("status").asText())
                || !"INR".equals(p.path("currency").asText())
                || p.path("amount").asLong(-1)
                        != ((BigDecimal) payment.get("amount"))
                                .movePointRight(2)
                                .longValueExact())
            throw new ResponseStatusException(CONFLICT, "Captured amount or currency mismatch");
        String ref = p.path("id").asText();
        if (!ref.matches("pay_[A-Za-z0-9]+"))
            throw new ResponseStatusException(BAD_REQUEST, "Invalid payment identifier");
        if (db.update(
                        "update payments set status='CAPTURED',gateway_payment_id=?,updated_at=now() where order_id=? and (gateway_payment_id is null or gateway_payment_id=?)",
                        ref,
                        id,
                        ref)
                != 1) throw new ResponseStatusException(CONFLICT, "Capture needs reconciliation");
        db.update(
                "insert into payment_attempts(gateway_payment_id,payment_id,status) values (?,?,'CAPTURED') on conflict(gateway_payment_id) do update set status='CAPTURED',updated_at=now()",
                ref,
                payment.get("id"));
        if ("PAYMENT_PENDING".equals(order.get("status"))) {
            if (Boolean.TRUE.equals(
                    db.queryForObject("select expires_at<=now() from orders where id=?", Boolean.class, id))) {
                inventory.settle(id, false);
                db.update("delete from coupon_usage where order_id=?", id);
                orders.status(id, "CANCELLED");
                order.put("status", "CANCELLED");
            } else orders.status(id, "PAID");
        }
        if ("CANCELLED".equals(order.get("status"))) {
            db.update(
                    "insert into refunds(id,order_id,status,reason) values (?,?,'REQUESTED','Capture after reservation expired') on conflict do nothing",
                    UUID.randomUUID(),
                    id);
            orders.status(id, "REFUND_INITIATED");
        }
    }
}
