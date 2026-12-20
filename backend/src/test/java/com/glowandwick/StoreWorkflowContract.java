package com.glowandwick;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.glowandwick.cart.Carts;
import com.glowandwick.checkout.*;
import com.glowandwick.order.Fulfilment;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
        properties = {
            "RAZORPAY_KEY_ID=unit",
            "RAZORPAY_KEY_SECRET=test-secret",
            "RAZORPAY_WEBHOOK_SECRET=test-webhook-secret"
        })
@AutoConfigureMockMvc
abstract class StoreWorkflowContract {
    @Autowired
    MockMvc http;

    @Autowired
    ObjectMapper json;

    @Autowired
    JdbcTemplate db;

    @Autowired
    CheckoutService checkout;

    @Autowired
    Carts carts;

    @Test
    void registrationRotationAndAdminBoundary() throws Exception {
        var email = UUID.randomUUID() + "@example.test";
        var body = Map.of("email", email, "password", "example-password", "name", "Buyer");
        var r = http.perform(post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(body)))
                .andExpect(status().isOk())
                .andReturn();
        var initial = json.readTree(r.getResponse().getContentAsString());
        http.perform(get("/api/v1/admin/orders")
                        .header(
                                "Authorization",
                                "Bearer " + initial.get("accessToken").asText()))
                .andExpect(status().isForbidden());
        var refresh = json.writeValueAsBytes(
                Map.of("refreshToken", initial.get("refreshToken").asText()));
        http.perform(post("/api/v1/auth/refresh")
                        .contentType("application/json")
                        .content(refresh))
                .andExpect(status().isOk());
        http.perform(post("/api/v1/auth/refresh")
                        .contentType("application/json")
                        .content(refresh))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void seededProductApiAndFilters() throws Exception {
        http.perform(get("/api/v1/products").param("q", "Amber Afterglow"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.items[0].variants[0].price").value(1190));
    }

    static CheckoutModels.Checkout input() {
        var ad = new CheckoutModels.Address("Buyer", "1 Main Road", "", "Pune", "Maharashtra", "411001", "9999999999");
        return new CheckoutModels.Checkout("buyer@example.test", ad, null, "STANDARD", "COD", null);
    }

    @Test
    void repeatCheckoutReturnsSameOrderAndReservesOnce() {
        String key = "g:" + UUID.randomUUID();
        UUID request = UUID.randomUUID();
        carts.set(key, 2, 1, true);
        var order = checkout.checkout(key, null, request, input());
        assertEquals(
                order.get("id"), checkout.checkout(key, null, request, input()).get("id"));
        assertTrue(carts.lines(key).isEmpty());
        assertEquals(
                1,
                db.queryForObject(
                        "select count(*) from inventory_transactions where order_id=?",
                        Integer.class,
                        order.get("id")));
    }

    @Test
    void buyersCannotReserveTheSameLastUnit() throws Exception {
        db.update("update inventory set stock=1,reserved=0 where variant_id=5");
        var a = "g:" + UUID.randomUUID();
        var b = "g:" + UUID.randomUUID();
        carts.set(a, 5, 1, true);
        carts.set(b, 5, 1, true);
        var gate = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<Boolean>> results = new ArrayList<>();
            for (var key : List.of(a, b))
                results.add(pool.submit(() -> {
                    gate.await();
                    try {
                        checkout.checkout(key, null, UUID.randomUUID(), input());
                        return true;
                    } catch (org.springframework.web.server.ResponseStatusException ex) {
                        assertEquals(409, ex.getStatusCode().value());
                        return false;
                    }
                }));
            gate.countDown();
            int successes = 0;
            for (var result : results) if (result.get(20, TimeUnit.SECONDS)) successes++;
            assertEquals(1, successes);
        }
    }

    @Test
    void personalizedLabelsSurviveGuestCartMergeAndCheckout() {
        long variant = db.queryForObject(
                "select v.id from product_variants v join customizable_products cp using(product_id) order by v.id limit 1",
                Long.class);
        String guest = "g:" + UUID.randomUUID();
        String account = "u:" + UUID.randomUUID();
        carts.set(guest, variant, 1, true, "For Mira");
        carts.set(guest, variant, 2, true, "For Arjun");
        carts.set(account, variant, 1, true, "For Mira");
        carts.merge(guest, account);
        assertTrue(carts.lines(guest).isEmpty());
        var result = checkout.checkout(account, null, UUID.randomUUID(), input());
        var labels = db.queryForList(
                "select inscription from order_items where order_id=? order by inscription",
                String.class,
                result.get("id"));
        assertEquals(List.of("For Arjun", "For Mira"), labels);
        assertEquals(
                4,
                db.queryForObject(
                        "select sum(quantity) from order_items where order_id=?", Integer.class, result.get("id")));
    }

    @Autowired
    Fulfilment fulfilment;

    @Test
    void webhookCaptureRejectsTamperingAndReplaysOnlyOnce() throws Exception {
        var order = pendingOrder(1);
        String event = UUID.randomUUID().toString();
        var payload = capturePayload(order);
        http.perform(post("/api/v1/payments/webhook")
                        .contentType("application/json")
                        .content(payload)
                        .header("X-Razorpay-Event-Id", event)
                        .header("X-Razorpay-Signature", "incorrect"))
                .andExpect(status().isBadRequest());
        assertEquals("PAYMENT_PENDING", statusOf(order));
        for (int i = 0; i < 2; i++) signedEvent(payload, event);
        assertEquals("PAID", statusOf(order));
        assertEquals(
                1,
                db.queryForObject(
                        "select count(*) from notifications where order_id=? and status='PAID'", Integer.class, order));
    }

    @Test
    void capturedAfterExpiryRequiresRefundAndLeavesReservationReleased() throws Exception {
        var order = pendingOrder(4);
        db.update("update orders set expires_at=now()-interval '1 minute' where id=?", order);
        fulfilment.expire();
        assertEquals("CANCELLED", statusOf(order));
        signedEvent(capturePayload(order), UUID.randomUUID().toString());
        assertEquals("REFUND_INITIATED", statusOf(order));
        assertEquals("RELEASED", db.queryForObject("select stock_state from orders where id=?", String.class, order));
        assertEquals(1, db.queryForObject("select count(*) from refunds where order_id=?", Integer.class, order));
    }

    private String statusOf(UUID id) {
        return db.queryForObject("select status from orders where id=?", String.class, id);
    }

    private UUID pendingOrder(long variant) {
        String owner = "g:" + UUID.randomUUID();
        carts.set(owner, variant, 1, true);
        var request = input();
        var result = checkout.checkout(
                owner,
                null,
                UUID.randomUUID(),
                new CheckoutModels.Checkout(
                        request.email(), request.shippingAddress(), null, "STANDARD", "RAZORPAY", null));
        UUID id = (UUID) result.get("id");
        db.update(
                "insert into payments(order_id,gateway_order_id,amount,currency) values(?,?,?,'INR')",
                id,
                "order_" + id.toString().replace("-", ""),
                result.get("total"));
        return id;
    }

    private byte[] capturePayload(UUID order) throws Exception {
        long paise = db.queryForObject("select total*100 from orders where id=?", Long.class, order);
        String reference = order.toString().replace("-", "");
        return json.writeValueAsBytes(Map.of(
                "event",
                "payment.captured",
                "payload",
                Map.of(
                        "payment",
                        Map.of(
                                "entity",
                                Map.of(
                                        "id",
                                        "pay_" + reference,
                                        "order_id",
                                        "order_" + reference,
                                        "amount",
                                        paise,
                                        "currency",
                                        "INR",
                                        "status",
                                        "captured")))));
    }

    private void signedEvent(byte[] bytes, String event) throws Exception {
        var hmac = javax.crypto.Mac.getInstance("HmacSHA256");
        hmac.init(new javax.crypto.spec.SecretKeySpec(
                "test-webhook-secret".getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
        http.perform(post("/api/v1/payments/webhook")
                        .contentType("application/json")
                        .content(bytes)
                        .header("X-Razorpay-Event-Id", event)
                        .header("X-Razorpay-Signature", HexFormat.of().formatHex(hmac.doFinal(bytes))))
                .andExpect(status().isOk());
    }

    @Test
    void webhookAcknowledgesPaymentsFromOtherSourcesWithoutChanges() throws Exception {
        long payments = db.queryForObject("select count(*) from payments", Long.class);
        long refunds = db.queryForObject("select count(*) from refunds", Long.class);
        String foreign = UUID.randomUUID().toString().replace("-", "");
        signedEvent(
                json.writeValueAsBytes(Map.of(
                        "event",
                        "payment.captured",
                        "payload",
                        Map.of(
                                "payment",
                                Map.of(
                                        "entity",
                                        Map.of(
                                                "id",
                                                "pay_" + foreign,
                                                "order_id",
                                                "order_" + foreign,
                                                "amount",
                                                50000,
                                                "currency",
                                                "INR",
                                                "status",
                                                "captured"))))),
                UUID.randomUUID().toString());
        signedEvent(
                json.writeValueAsBytes(Map.of(
                        "event",
                        "refund.processed",
                        "payload",
                        Map.of(
                                "refund",
                                Map.of(
                                        "entity",
                                        Map.of(
                                                "id",
                                                "rfnd_" + foreign,
                                                "payment_id",
                                                "pay_" + foreign,
                                                "amount",
                                                50000))))),
                UUID.randomUUID().toString());
        assertEquals(payments, db.queryForObject("select count(*) from payments", Long.class));
        assertEquals(refunds, db.queryForObject("select count(*) from refunds", Long.class));
    }

    @Test
    void captureAfterDeadlineBeforeCleanupQueuesRefund() throws Exception {
        var id = pendingOrder(4);
        db.update("update orders set expires_at=now()-interval '1 second' where id=?", id);
        signedEvent(capturePayload(id), UUID.randomUUID().toString());
        assertEquals("REFUND_INITIATED", statusOf(id));
        assertEquals("RELEASED", db.queryForObject("select stock_state from orders where id=?", String.class, id));
    }

    @Test
    void processedPartialRefundIsCountedOnceAndReducesRefundableBalance() throws Exception {
        var order = pendingOrder(2);
        signedEvent(capturePayload(order), UUID.randomUUID().toString());
        String email = UUID.randomUUID() + "@example.test";
        long actor = db.queryForObject(
                "insert into users(name,email,password_hash) values('Fixture',?,'unused') returning id",
                Long.class,
                email);
        String ref = "rfnd_" + UUID.randomUUID().toString().replace("-", "");
        String payment =
                db.queryForObject("select gateway_payment_id from payments where order_id=?", String.class, order);
        db.update(
                "insert into partial_refunds(id,order_id,amount,reason,actor_id,status,gateway_id) values (?,?,10,'Damaged packaging',?,'SUBMITTED',?)",
                UUID.randomUUID(),
                order,
                actor,
                ref);
        byte[] bytes = json.writeValueAsBytes(Map.of(
                "event",
                "refund.processed",
                "payload",
                Map.of("refund", Map.of("entity", Map.of("id", ref, "payment_id", payment, "amount", 1000)))));
        String event = UUID.randomUUID().toString();
        signedEvent(bytes, event);
        signedEvent(bytes, event);
        assertEquals(
                "PROCESSED",
                db.queryForObject("select status from partial_refunds where gateway_id=?", String.class, ref));
        db.update(
                "insert into refunds(id,order_id,reason,status) values(?,?,'Rest of order','REQUESTED')",
                UUID.randomUUID(),
                order);
        assertTrue(db.queryForObject(
                "select r.amount+10=o.total from refunds r join orders o on o.id=r.order_id where o.id=?",
                Boolean.class,
                order));
    }

    @Test
    void marketingRequiresConsentAndSendsEachEligibleMessageOnce() {
        com.glowandwick.newsletter.MarketingAssertions.verify(db);
    }
}
