package com.glowandwick.checkout;

import static com.glowandwick.checkout.CheckoutModels.*;
import static org.springframework.http.HttpStatus.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.glowandwick.cart.Carts;
import com.glowandwick.inventory.ReservationService;
import com.glowandwick.order.OrderStore;
import com.glowandwick.payment.Razorpay;
import com.glowandwick.security.*;
import java.math.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class CheckoutService implements CheckoutOperations {
    private final JdbcTemplate db;
    private final Carts carts;
    private final OrderStore orders;
    private final ReservationService inventory;
    private final Razorpay gateway;
    private final ObjectMapper mapper;
    private final com.glowandwick.shipping.ShippingProvider shipping;

    public CheckoutService(
            JdbcTemplate db,
            Carts carts,
            OrderStore orders,
            ReservationService inventory,
            Razorpay gateway,
            ObjectMapper mapper,
            com.glowandwick.shipping.ShippingProvider shipping) {
        this.db = db;
        this.shipping = shipping;
        this.carts = carts;
        this.orders = orders;
        this.inventory = inventory;
        this.gateway = gateway;
        this.mapper = mapper;
    }

    public Options options() {
        return db.queryForObject(
                "select * from checkout_settings where id=1",
                (r, i) -> new Options(
                        r.getBoolean("cod_enabled"),
                        r.getBoolean("online_enabled") && gateway.enabled(),
                        r.getBigDecimal("free_shipping_threshold"),
                        r.getBigDecimal("standard_fee"),
                        r.getBigDecimal("express_fee"),
                        r.getBigDecimal("tax_rate"),
                        r.getBigDecimal("gift_wrap_fee")));
    }

    private static BigDecimal amount(Map<String, Object> l) {
        return ((BigDecimal) l.get("price")).multiply(BigDecimal.valueOf((int) l.get("quantity")));
    }

    private record Promotion(Long id, BigDecimal discount, boolean freeShipping) {}

    /** {@code claim} locks the coupon row so its usage limits hold at checkout. Quotes only read it. */
    private Promotion promotion(
            String key, String code, BigDecimal subtotal, List<Map<String, Object>> lines, boolean claim) {
        if (code == null || code.isBlank()) return new Promotion(null, BigDecimal.ZERO, false);
        var coupon = db
                .queryForList(
                        "select * from coupons where code=? and active and (starts_at is null or starts_at<=now()) and (expires_at is null or expires_at>now())"
                                + (claim ? " for update" : ""),
                        code.strip().toUpperCase(Locale.ROOT))
                .stream()
                .findFirst()
                .orElseThrow(CheckoutService::invalidCoupon);
        Long id = (Long) coupon.get("id");
        Integer limit = (Integer) coupon.get("usage_limit");
        if (limit != null
                && db.queryForObject("select count(*) from coupon_usage where coupon_id=?", Long.class, id) >= limit)
            throw invalidCoupon();
        if (subtotal.compareTo((BigDecimal) coupon.get("min_order")) < 0) throw invalidCoupon();
        Integer personal = (Integer) coupon.get("per_customer_limit");
        boolean first = Boolean.TRUE.equals(coupon.get("first_order"));
        if ((first || personal != null) && !key.startsWith("u:")) throw invalidCoupon();
        if (personal != null
                && db.queryForObject(
                                "select count(*) from coupon_usage cu join orders o on o.id=cu.order_id where cu.coupon_id=? and o.owner_key=?",
                                Long.class,
                                id,
                                key)
                        >= personal) throw invalidCoupon();
        if (first
                && db.queryForObject(
                                "select count(*) from orders where owner_key=? and status<>'CANCELLED'",
                                Long.class,
                                key)
                        > 0) throw invalidCoupon();
        var collection = coupon.get("collection_id");
        Set<Long> members = collection == null
                ? Set.of()
                : new HashSet<>(db.queryForList(
                        "select cp.product_id from collection_products cp join published_collections c on c.id=cp.collection_id where cp.collection_id=? and c.active",
                        Long.class,
                        collection));
        BigDecimal eligible = lines.stream()
                .filter(l -> collection == null || members.contains(l.get("productId")))
                .filter(l -> coupon.get("product_id") == null
                        || coupon.get("product_id").equals(l.get("productId")))
                .filter(l -> coupon.get("category_id") == null
                        || coupon.get("category_id").equals(l.get("categoryId")))
                .map(CheckoutService::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (eligible.signum() == 0) throw invalidCoupon();
        if ("FREE_SHIPPING".equals(coupon.get("type"))) return new Promotion(id, BigDecimal.ZERO, true);
        BigDecimal value = (BigDecimal) coupon.get("value");
        BigDecimal discount = "FIXED".equals(coupon.get("type"))
                ? value
                : eligible.multiply(value).movePointLeft(2);
        if (coupon.get("max_discount") instanceof BigDecimal maximum) discount = discount.min(maximum);
        return new Promotion(id, discount.min(eligible).setScale(2, RoundingMode.HALF_UP), false);
    }

    private static ResponseStatusException invalidCoupon() {
        return new ResponseStatusException(UNPROCESSABLE_ENTITY, "Coupon is unavailable for this bag");
    }

    private record Priced(Quote quote, Long coupon) {}

    private Priced price(
            String key,
            List<Map<String, Object>> lines,
            String code,
            String delivery,
            boolean giftWrap,
            boolean claim) {
        if (!Set.of("STANDARD", "EXPRESS").contains(delivery))
            throw new ResponseStatusException(BAD_REQUEST, "Unknown delivery method");
        var options = options();
        var subtotal = lines.stream().map(CheckoutService::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        var promo = promotion(key, code, subtotal, lines, claim);
        var net = subtotal.subtract(promo.discount);
        BigDecimal shipping = promo.freeShipping || lines.isEmpty()
                ? BigDecimal.ZERO
                : "EXPRESS".equals(delivery)
                        ? options.expressFee()
                        : net.compareTo(options.freeShippingThreshold()) >= 0 ? BigDecimal.ZERO : options.standardFee();
        BigDecimal wrapping = giftWrap && !lines.isEmpty() ? options.giftWrapFee() : BigDecimal.ZERO;
        BigDecimal tax =
                net.add(wrapping).multiply(options.taxRate()).movePointLeft(2).setScale(2, RoundingMode.HALF_UP);
        return new Priced(
                new Quote(
                        subtotal,
                        promo.discount,
                        shipping,
                        tax,
                        net.add(wrapping).add(shipping).add(tax),
                        "INR",
                        wrapping),
                promo.id);
    }

    public Quote quote(String key, String code, String delivery) {
        return quote(key, code, delivery, false);
    }

    public Quote quote(String key, String code, String delivery, boolean giftWrap) {
        return price(key, carts.lines(key), code, delivery, giftWrap, false).quote;
    }

    private String json(Object value) {
        try {
            return mapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public Map<String, Object> checkout(String key, Long user, UUID request, Checkout input) {
        long cart = carts.lock(key);
        String hash = Tokens.digest(json(input));
        var existing = db.queryForList(
                "select id,request_hash from orders where owner_key=? and idempotency_key=?", key, request);
        if (!existing.isEmpty()) {
            var row = existing.getFirst();
            if (!hash.equals(row.get("request_hash")))
                throw new ResponseStatusException(CONFLICT, "Checkout key is already in use");
            return orders.find((UUID) row.get("id"), key);
        }
        if (!shipping.check(input.shippingAddress().pin()).serviceable())
            throw new ResponseStatusException(UNPROCESSABLE_ENTITY, "Delivery is unavailable for this PIN code");
        var rows = carts.lines(key);
        if (rows.isEmpty()) throw new ResponseStatusException(CONFLICT, "Your bag is empty");
        var priced = price(key, rows, input.couponCode(), input.deliveryMethod(), input.giftWrap(), true);
        var q = priced.quote;
        boolean cod = input.paymentMethod().equals("COD");
        if (cod && !options().codEnabled())
            throw new ResponseStatusException(CONFLICT, "Cash on delivery is unavailable");
        if (!cod) {
            gateway.requireEnabled();
            if (!options().onlineEnabled())
                throw new ResponseStatusException(CONFLICT, "Online payments are unavailable");
            if (q.total().compareTo(BigDecimal.ONE) < 0)
                throw new ResponseStatusException(
                        UNPROCESSABLE_ENTITY, "Choose cash on delivery for orders under one rupee");
        }
        var id = UUID.randomUUID();
        String state = cod ? "CONFIRMED" : "PAYMENT_PENDING";
        db.update(
                """
  insert into orders(id,user_id,owner_key,idempotency_key,request_hash,email,status,payment_method,delivery_method,shipping_address,billing_address,coupon_id,subtotal,discount,shipping,tax,total,stock_state,expires_at)
  values (?,?,?,?,?,?,?,?,?,?::jsonb,?::jsonb,?,?,?,?,?,?,'RESERVED',case when ? then null else now()+interval '20 minutes' end)
  """,
                id,
                user,
                key,
                request,
                hash,
                input.email(),
                state,
                input.paymentMethod(),
                input.deliveryMethod(),
                json(input.shippingAddress()),
                json(input.billingAddress() == null ? input.shippingAddress() : input.billingAddress()),
                priced.coupon,
                q.subtotal(),
                q.discount(),
                q.shipping(),
                q.tax(),
                q.total(),
                cod);
        if (input.giftWrap() || input.giftMessage() != null)
            db.update(
                    "update orders set gift_wrapped=?,gift_wrap_fee=?,gift_message=? where id=?",
                    input.giftWrap(),
                    q.giftWrapFee(),
                    Objects.toString(input.giftMessage(), "").strip(),
                    id);
        for (var r : rows) {
            var l = new Line(
                    (long) r.get("variantId"),
                    (long) r.get("categoryId"),
                    (String) r.get("name"),
                    (String) r.get("variantName"),
                    (int) r.get("quantity"),
                    (BigDecimal) r.get("price"),
                    true);
            if ((int) r.get("stock") < l.quantity())
                throw new ResponseStatusException(CONFLICT, "Unavailable quantity for " + l.name());
            inventory.reserve(id, l);
            db.update(
                    "insert into order_items(order_id,variant_id,name,variant_name,quantity,price,inscription) values (?,?,?,?,?,?,?)",
                    id,
                    l.variantId(),
                    l.name(),
                    l.variantName(),
                    l.quantity(),
                    l.price(),
                    r.get("inscription"));
        }
        if (priced.coupon != null)
            db.update(
                    "update orders set coupon_code_snapshot=(select code from coupons where id=?) where id=?",
                    priced.coupon,
                    id);
        if (priced.coupon != null)
            db.update("insert into coupon_usage(order_id,coupon_id) values (?,?)", id, priced.coupon);
        db.update("delete from cart_items where cart_id=?", cart);
        if (cod) orders.status(id, state);
        return orders.find(id, key);
    }
}
