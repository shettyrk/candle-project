package com.glowandwick.admin;

import com.glowandwick.checkout.CheckoutModels.Options;
import com.glowandwick.checkout.CheckoutService;
import com.glowandwick.order.OrderStore;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin")
public class Operations {
    private final JdbcTemplate db;
    private final OrderStore orders;
    private final CheckoutService checkout;

    public Operations(JdbcTemplate db, OrderStore orders, CheckoutService checkout) {
        this.db = db;
        this.orders = orders;
        this.checkout = checkout;
    }

    @GetMapping({"/dashboard", "/analytics"})
    Object dashboard(
            @RequestParam(required = false) java.time.LocalDate from,
            @RequestParam(required = false) java.time.LocalDate to) {
        var zone = java.time.ZoneId.of("Asia/Kolkata");
        if (to == null) to = java.time.LocalDate.now(zone);
        if (from == null) from = to.minusDays(29);
        if (from.isAfter(to) || from.plusYears(3).isBefore(to))
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Invalid reporting range");
        var start = from.atStartOfDay(zone).toOffsetDateTime();
        var end = to.plusDays(1).atStartOfDay(zone).toOffsetDateTime();
        String cohort =
                """
            with cohort as (select o.*,coalesce(p.status='CAPTURED',false) or
             (o.payment_method='COD' and exists(select 1 from notifications n where n.order_id=o.id and n.status='DELIVERED')) collected,
             coalesce(r.status='PROCESSED',false) refunded,
             (case when r.status='PROCESSED' then r.amount else 0 end)+pr.amount refunded_amount,
             (case when r.status='PROCESSED' then 1 else 0 end)+pr.events refund_events from orders o left join payments p on p.order_id=o.id
             left join refunds r on r.order_id=o.id cross join lateral (select coalesce(sum(amount),0) amount,count(*) events from partial_refunds where order_id=o.id and status='PROCESSED') pr where o.created_at>=? and o.created_at<?)
            """;
        var r = db.queryForMap(
                cohort
                        + """
            select count(*) orders,count(*) filter(where collected) as "paidOrders",
            count(*) filter(where status in ('PAYMENT_PENDING','CREATED','CONFIRMED')) pending,
            count(*) filter(where status='CANCELLED') cancelled,
            coalesce(sum(total) filter(where collected),0) as "grossSales",
            coalesce(sum(refunded_amount),0) as "refundAmount",coalesce(sum(refund_events),0) refunds,
            coalesce(sum(total) filter(where collected),0)-coalesce(sum(refunded_amount),0) revenue,
            coalesce(avg(total) filter(where collected),0) as "averageOrderValue" from cohort
            """,
                start,
                end);
        r.putAll(db.queryForMap(
                """
            select (select count(*) from products) products,(select count(*) from products where active) as "activeProducts",
            (select count(*) from users u where exists(select 1 from user_roles ur join roles r on r.id=ur.role_id where ur.user_id=u.id and r.name='CUSTOMER')) customers,
            (select count(*) from users u where u.created_at>=? and u.created_at<? and exists(select 1 from user_roles ur join roles r on r.id=ur.role_id where ur.user_id=u.id and r.name='CUSTOMER')) as "newCustomers",
            count(*) filter(where stock-reserved between 1 and 4) as "lowStock",count(*) filter(where stock=reserved) as "outOfStock" from inventory
            """,
                start,
                end));
        r.put(
                "recentOrders",
                db.queryForList(
                        cohort + " select id,email,total,status from cohort order by created_at desc limit 8",
                        start,
                        end));
        r.put(
                "bestSellers",
                db.queryForList(
                        cohort
                                + " select i.name,sum(i.quantity) units from order_items i join cohort c on c.id=i.order_id where collected and not refunded group by i.name order by units desc limit 8",
                        start,
                        end));
        r.put(
                "categories",
                db.queryForList(
                        cohort
                                + " select k.name,sum(i.quantity) units from order_items i join cohort c on c.id=i.order_id join product_variants v on v.id=i.variant_id join products p on p.id=v.product_id join categories k on k.id=p.category_id where collected and not refunded group by k.name order by units desc limit 8",
                        start,
                        end));
        r.put(
                "distribution",
                db.queryForList(
                        cohort + " select status,count(*) orders from cohort group by status order by orders desc",
                        start,
                        end));
        r.put(
                "sales",
                db.queryForList(
                        cohort
                                + " select (created_at at time zone 'Asia/Kolkata')::date as day,count(*) orders,coalesce(sum(total) filter(where collected),0)-coalesce(sum(refunded_amount),0) revenue from cohort group by 1 order by 1",
                        start,
                        end));
        return r;
    }

    @GetMapping("/customers")
    Object customers(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page) {
        return db.queryForList(
                "select id,name,email,active,support_notes,created_at from users where name ilike ? or email ilike ? order by id desc limit 50 offset ?",
                "%" + q + "%",
                "%" + q + "%",
                50L * Math.max(0, page));
    }

    @GetMapping("/customers/{id}/orders")
    Object history(@PathVariable long id) {
        return orders.list("u:" + id, "", "", 0, 100);
    }

    record Customer(boolean active, @Size(max = 3000) String notes) {}

    @PutMapping("/customers/{id}")
    void customer(@PathVariable long id, @Valid @RequestBody Customer c) {
        int changed = db.update(
                "update users set active=?,support_notes=?,security_version=security_version+case when active<>? then 1 else 0 end where id=? and not exists(select 1 from user_roles ur join roles r on ur.role_id=r.id where ur.user_id=? and r.name='ADMIN')",
                c.active,
                Objects.toString(c.notes, ""),
                c.active,
                id,
                id);
        if (changed == 0)
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.CONFLICT, "Customer account cannot be changed");
    }

    @GetMapping("/settings")
    Object settings() {
        var o = checkout.options();
        return Map.of(
                "codEnabled",
                o.codEnabled(),
                "onlineEnabled",
                db.queryForObject("select online_enabled from checkout_settings where id=1", Boolean.class),
                "onlineAvailable",
                o.onlineEnabled(),
                "standardFee",
                o.standardFee(),
                "expressFee",
                o.expressFee(),
                "freeShippingThreshold",
                o.freeShippingThreshold(),
                "taxRate",
                o.taxRate(),
                "giftWrapFee",
                o.giftWrapFee());
    }

    @PutMapping("/settings")
    void update(@Valid @RequestBody Options o) {
        db.update(
                "update checkout_settings set cod_enabled=?,free_shipping_threshold=?,standard_fee=?,express_fee=?,tax_rate=?,online_enabled=?,gift_wrap_fee=coalesce(?,gift_wrap_fee) where id=1",
                o.codEnabled(),
                o.freeShippingThreshold(),
                o.standardFee(),
                o.expressFee(),
                o.taxRate(),
                o.onlineEnabled(),
                o.giftWrapFee());
    }

    record Coupon(
            @Pattern(regexp = "[A-Z0-9_-]{2,32}") @NotBlank String code,
            @Pattern(regexp = "PERCENT|FIXED|FREE_SHIPPING") @NotBlank String type,
            @Positive @NotNull BigDecimal value,
            @PositiveOrZero @NotNull BigDecimal minOrder,
            @PositiveOrZero BigDecimal maxDiscount,
            @Positive Integer usageLimit,
            OffsetDateTime expiresAt,
            Long categoryId,
            Long productId,
            Long collectionId,
            OffsetDateTime startsAt,
            @Positive Integer perCustomerLimit,
            boolean firstOrder,
            boolean active) {}

    @PostMapping("/coupons")
    void coupon(@Valid @RequestBody Coupon c) {
        db.update(
                "insert into coupons(code,type,value,min_order,max_discount,usage_limit,expires_at,category_id,active,product_id,collection_id,starts_at,per_customer_limit,first_order) values (?,?,?,?,?,?,?,?,?,?,?,?,?,?) on conflict(code) do update set type=excluded.type,value=excluded.value,min_order=excluded.min_order,max_discount=excluded.max_discount,usage_limit=excluded.usage_limit,expires_at=excluded.expires_at,category_id=excluded.category_id,active=excluded.active,product_id=excluded.product_id,collection_id=excluded.collection_id,starts_at=excluded.starts_at,per_customer_limit=excluded.per_customer_limit,first_order=excluded.first_order",
                c.code,
                c.type,
                c.value,
                c.minOrder,
                c.maxDiscount,
                c.usageLimit,
                c.expiresAt,
                c.categoryId,
                c.active,
                c.productId,
                c.collectionId,
                c.startsAt,
                c.perCustomerLimit,
                c.firstOrder);
    }

    @GetMapping("/coupons")
    Object coupons(@RequestParam(defaultValue = "0") int page) {
        return db.queryForList("select * from coupons order by id desc limit 50 offset ?", 50L * Math.max(0, page));
    }

    @GetMapping("/subscribers")
    Object subscribers(@RequestParam(defaultValue = "0") int page) {
        return db.queryForList(
                "select id,email,created_at from newsletter_subscribers order by id desc limit 100 offset ?",
                100L * Math.max(0, page));
    }

    @DeleteMapping("/subscribers/{id}")
    void unsubscribe(@PathVariable long id) {
        db.update("delete from newsletter_subscribers where id=?", id);
    }

    record InquiryUpdate(
            @NotBlank @Pattern(regexp = "OPEN|IN_PROGRESS|CLOSED") String status, @Size(max = 3000) String notes) {}

    @PutMapping("/messages/{id}")
    void respond(@PathVariable long id, @Valid @RequestBody InquiryUpdate update) {
        if (db.update(
                        "update contact_messages set status=?,admin_notes=?,updated_at=now() where id=?",
                        update.status,
                        Objects.toString(update.notes, ""),
                        id)
                == 0)
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.NOT_FOUND, "Inquiry unavailable");
    }

    @GetMapping("/messages")
    Object messages(@RequestParam(defaultValue = "0") int page) {
        return db.queryForList(
                "select * from contact_messages order by id desc limit 50 offset ?", 50L * Math.max(0, page));
    }
}
