package com.glowandwick.order;

import static org.springframework.http.HttpStatus.*;

import com.glowandwick.inventory.ReservationService;
import com.glowandwick.payment.Razorpay;
import com.glowandwick.security.Owner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
@Transactional
public class Fulfilment {
    private final OrderStore orders;
    private final JdbcTemplate db;
    private final ReservationService inventory;
    private final Owner owner;
    private final Razorpay gateway;
    private final com.glowandwick.shipping.ShippingProvider shipping;

    public Fulfilment(
            OrderStore orders,
            JdbcTemplate db,
            ReservationService inventory,
            Owner owner,
            Razorpay gateway,
            com.glowandwick.shipping.ShippingProvider shipping) {
        this.orders = orders;
        this.db = db;
        this.shipping = shipping;
        this.inventory = inventory;
        this.owner = owner;
        this.gateway = gateway;
    }

    record Transition(
            @NotBlank String status,
            @Size(max = 100) String trackingNumber,
            @Size(max = 100) String carrier,
            @Size(max = 1000) @Pattern(regexp = "(?:https://[^\\s]+)?") String trackingUrl) {}

    record Reason(@NotBlank @Size(max = 500) String reason) {}

    @GetMapping("/admin/orders")
    Object list(
            @RequestParam(defaultValue = "") String q,
            @RequestParam(defaultValue = "") String status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "") String orderStatus,
            @RequestParam(defaultValue = "") String paymentStatus,
            @RequestParam(defaultValue = "") String fulfillmentStatus,
            @RequestParam(required = false) java.time.LocalDate from,
            @RequestParam(required = false) java.time.LocalDate to,
            @RequestParam(defaultValue = "newest") String sort) {
        return orders.list(
                null,
                q,
                status,
                page,
                30,
                new OrderStore.OrderFilters(orderStatus, paymentStatus, fulfillmentStatus, from, to, sort));
    }

    @GetMapping("/admin/orders/{id}")
    Object get(@PathVariable UUID id) {
        var detail = orders.find(id, null);
        detail.put("allowedTransitions", transitions((String) detail.get("status")));
        detail.put(
                "supportNotes",
                db.queryForList(
                        "select n.body,u.name as author,n.created_at from order_support_notes n join users u on u.id=n.actor_id where n.order_id=? order by n.id desc",
                        id));
        return detail;
    }

    record SupportNote(@NotBlank @Size(max = 1500) String body) {}

    @PostMapping("/admin/orders/{id}/notes")
    void addNote(@PathVariable UUID id, @Valid @RequestBody SupportNote note) {
        orders.lock(id, null);
        db.update(
                "insert into order_support_notes(order_id,actor_id,body) values(?,?,?)",
                id,
                owner.required(),
                note.body.strip());
    }

    private static List<String> transitions(String status) {
        return switch (status) {
            case "PAYMENT_PENDING" -> List.of("CANCELLED");
            case "PAID" -> List.of("CONFIRMED", "CANCELLED");
            case "CONFIRMED" -> List.of("PROCESSING", "CANCELLED");
            case "PROCESSING" -> List.of("SHIPPED", "CANCELLED");
            case "SHIPPED" -> List.of("OUT_FOR_DELIVERY");
            case "OUT_FOR_DELIVERY" -> List.of("DELIVERED");
            default -> List.of();
        };
    }

    @PutMapping("/admin/orders/{id}/status")
    void transition(@PathVariable UUID id, @Valid @RequestBody Transition r) {
        var o = orders.lock(id, null);
        String old = (String) o.get("status");
        if (old.equals(r.status)) return;
        if (!transitions(old).contains(r.status)) throw conflict();
        if (r.status.equals("CANCELLED")) {
            cancel(id);
            return;
        }
        if ("SHIPPED".equals(r.status)) {
            shipping.ship(id, r.carrier, r.trackingNumber, r.trackingUrl);
        }
        if ("DELIVERED".equals(r.status)) inventory.settle(id, true);
        orders.status(id, r.status);
    }

    private ResponseStatusException conflict() {
        return new ResponseStatusException(CONFLICT, "This action is unavailable for the current order status");
    }

    private void cancel(UUID id) {
        inventory.settle(id, false);
        db.update("delete from coupon_usage where order_id=?", id);
        orders.status(id, "CANCELLED");
        if (Boolean.TRUE.equals(db.queryForObject(
                "select exists(select 1 from payments where order_id=? and status='CAPTURED')", Boolean.class, id)))
            refundRequest(id, "Cancelled paid order");
    }

    @Scheduled(fixedDelay = 60000)
    public void expire() {
        for (var id : db.queryForList(
                "select id from orders where status='PAYMENT_PENDING' and expires_at<=now() order by expires_at limit 50 for update skip locked",
                UUID.class)) cancel(id);
    }

    private void refundRequest(UUID id, String reason) {
        db.update(
                "insert into refunds(id,order_id,status,reason) values (?,?,'REQUESTED',?) on conflict do nothing",
                UUID.randomUUID(),
                id,
                reason);
        orders.status(id, "REFUND_INITIATED");
    }

    @PostMapping("/orders/{id}/refund")
    void request(@PathVariable UUID id, @Valid @RequestBody Reason r) {
        var o = orders.lock(id, owner.key());
        if (!"DELIVERED".equals(o.get("status"))) throw conflict();
        if (db.queryForObject(
                        "select count(*) from partial_refunds where order_id=? and status in ('REQUESTED','SUBMITTED')",
                        Integer.class,
                        id)
                > 0) throw new ResponseStatusException(CONFLICT, "A partial refund is awaiting processing");
        refundRequest(id, r.reason);
    }

    @PostMapping("/admin/orders/{id}/refund")
    void refund(@PathVariable UUID id) {
        var o = orders.lock(id, null);
        var r = db.queryForMap("select * from refunds where order_id=?", id);
        if (!Set.of("REQUESTED", "FAILED").contains(r.get("status"))) return;
        if (!"RAZORPAY".equals(o.get("payment_method")))
            throw new ResponseStatusException(CONFLICT, "Record manual COD reimbursement separately");
        var payment = db.queryForObject("select gateway_payment_id from payments where order_id=?", String.class, id);
        UUID attempt = "FAILED".equals(r.get("status"))
                ? UUID.nameUUIDFromBytes(
                        r.get("gateway_id").toString().getBytes(java.nio.charset.StandardCharsets.UTF_8))
                : (UUID) r.get("id");
        var result = gateway.refund(
                payment,
                attempt,
                ((BigDecimal) r.get("amount")).movePointRight(2).longValueExact());
        db.update(
                "update refunds set gateway_id=?,status='SUBMITTED' where order_id=?",
                result.get("id").asText(),
                id);
    }

    record Reimbursement(@NotBlank @Size(max = 150) String reference) {}

    @PostMapping("/admin/orders/{id}/cod-reimbursement")
    void reimbursement(@PathVariable UUID id, @Valid @RequestBody Reimbursement r) {
        var o = orders.lock(id, null);
        if (!"COD".equals(o.get("payment_method")) || !"REFUND_INITIATED".equals(o.get("status"))) throw conflict();
        db.update(
                "insert into cod_reimbursements(order_id,reference,recorded_by) values (?,?,?)",
                id,
                r.reference,
                owner.required());
        db.update("update refunds set status='PROCESSED',updated_at=now() where order_id=?", id);
        orders.status(id, "REFUNDED");
    }

    @GetMapping(value = "/admin/orders/{id}/invoice", produces = "text/plain")
    String invoice(@PathVariable UUID id) {
        var o = orders.find(id, null);
        return formatInvoice(id, o);
    }

    @GetMapping(value = "/orders/{id}/invoice", produces = "text/plain")
    String buyerInvoice(@PathVariable UUID id) {
        return formatInvoice(id, orders.find(id, owner.key()));
    }

    @GetMapping("/account/returns")
    Object returns(@RequestParam(defaultValue = "0") int page) {
        return db.queryForList(
                "select r.order_id,r.reason,r.status from refunds r join orders o on o.id=r.order_id where o.user_id=? order by r.created_at desc limit 20 offset ?",
                owner.required(),
                20L * Math.max(0, page));
    }

    @GetMapping(value = "/admin/orders/{id}/packing-slip", produces = "text/plain")
    String packingSlip(@PathVariable UUID id) {
        var o = orders.find(id, null);
        var text = new StringBuilder("Glow & Wick\nPacking slip ")
                .append(id)
                .append("\nShip to ")
                .append(o.get("shippingAddress"))
                .append("\n");
        for (var line : db.queryForList(
                "select sku_snapshot,name,variant_name,quantity,inscription from order_items where order_id=? order by id",
                id))
            text.append(line.get("quantity"))
                    .append(" × ")
                    .append(line.get("name"))
                    .append(" · ")
                    .append(line.get("variant_name"))
                    .append(" ")
                    .append(Objects.toString(line.get("sku_snapshot"), ""))
                    .append(" ")
                    .append(line.get("inscription"))
                    .append("\n");
        if (Boolean.TRUE.equals(o.get("giftWrap"))) text.append("Gift wrap requested\n");
        if (o.get("giftMessage") != null) text.append(o.get("giftMessage"));
        return text.toString();
    }

    private String formatInvoice(UUID id, Map<String, Object> o) {
        var result = new StringBuilder("Glow & Wick\nOrder invoice " + id + "\n" + o.get("email") + "\n");
        for (var line : db.queryForList("select name,quantity,price from order_items where order_id=?", id))
            result.append(line.get("name"))
                    .append(" × ")
                    .append(line.get("quantity"))
                    .append(" @ INR ")
                    .append(line.get("price"))
                    .append('\n');
        for (String k : List.of("subtotal", "discount", "giftWrapFee", "shipping", "tax", "total"))
            result.append(k).append(" INR ").append(o.get(k)).append('\n');
        return result.toString();
    }
}
