package com.glowandwick.order;

import static org.springframework.http.HttpStatus.NOT_FOUND;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class OrderStore {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(OrderStore.class);
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public OrderStore(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    public Map<String, Object> lock(UUID id, String owner) {
        var rows = db.queryForList("select * from orders where id=? for update", id);
        if (rows.isEmpty() || (owner != null && !owner.equals(rows.getFirst().get("owner_key"))))
            throw new ResponseStatusException(NOT_FOUND, "Order unavailable");
        return rows.getFirst();
    }

    private static final String FIELDS =
            """
      select o.id,o.status,o.email,o.payment_method as "paymentMethod",o.delivery_method as "deliveryMethod",
        o.gift_wrapped as "giftWrap",o.gift_wrap_fee as "giftWrapFee",o.gift_message as "giftMessage",o.subtotal,o.discount,o.shipping,o.tax,o.total,o.currency,o.created_at as "createdAt",
        st.order_status as "orderStatus",st.payment_status as "financialStatus",st.fulfillment_status as "fulfillmentStatus",s.tracking_url as "trackingUrl",s.tracking_number as "trackingNumber",s.carrier,r.status as "refundStatus",pay.status as "paymentStatus"
      from orders o join order_states st on st.id=o.id left join shipments s on s.order_id=o.id left join refunds r on r.order_id=o.id left join payments pay on pay.order_id=o.id
      """;

    public Map<String, Object> find(UUID id, String owner) {
        List<Map<String, Object>> rows =
                db.queryForList(FIELDS + " where o.id=? and (?::text is null or o.owner_key=?)", id, owner, owner);
        if (rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND, "Order unavailable");
        Map<String, Object> result = rows.getFirst();
        var addresses =
                db.queryForMap("select shipping_address::text,billing_address::text from orders where id=?", id);
        for (String key : List.of("shipping", "billing")) {
            try {
                result.put(key + "Address", json.readTree((String) addresses.get(key + "_address")));
            } catch (Exception ex) {
                throw new IllegalStateException(ex);
            }
        }
        result.put(
                "partialRefunds",
                db.queryForList(
                        "select id,amount,reason,status from partial_refunds where order_id=? order by created_at,id",
                        id));
        result.put(
                "timeline",
                db.queryForList("select status,created_at from order_status_history where order_id=? order by id", id));
        result.put(
                "items",
                db.queryForList(
                        "select variant_id as \"variantId\",name,variant_name as \"variantName\",quantity,price,inscription,sku_snapshot,image_snapshot from order_items where order_id=? order by id",
                        id));
        return result;
    }

    public Map<String, Object> list(String owner, String q, String status, int page, int size) {
        return list(owner, q, status, page, size, OrderFilters.defaults());
    }

    public record OrderFilters(
            String orderStatus,
            String paymentStatus,
            String fulfillmentStatus,
            java.time.LocalDate from,
            java.time.LocalDate to,
            String sort) {
        static OrderFilters defaults() {
            return new OrderFilters("", "", "", null, null, "newest");
        }
    }

    public Map<String, Object> list(String owner, String q, String status, int page, int size, OrderFilters filters) {
        var where = new StringBuilder(" where true");
        var args = new ArrayList<Object>();
        if (owner != null) {
            where.append(" and o.owner_key=?");
            args.add(owner);
        }
        if (!q.isBlank()) {
            where.append(
                    " and (o.id::text ilike ? or o.email ilike ? or o.shipping_address->>'name' ilike ? or o.shipping_address->>'phone' ilike ?)");
            args.addAll(Collections.nCopies(4, "%" + q + "%"));
        }
        Map.of(
                        "o.status",
                        status,
                        "st.order_status",
                        filters.orderStatus,
                        "st.payment_status",
                        filters.paymentStatus,
                        "st.fulfillment_status",
                        filters.fulfillmentStatus)
                .forEach((column, value) -> {
                    if (!value.isBlank()) {
                        where.append(" and ").append(column).append("=?");
                        args.add(value);
                    }
                });
        var zone = java.time.ZoneId.of("Asia/Kolkata");
        if (filters.from != null && filters.to != null && filters.from.isAfter(filters.to))
            throw new ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Start date must precede the end date");
        if (filters.from != null) {
            where.append(" and o.created_at>=?");
            args.add(java.sql.Timestamp.from(filters.from.atStartOfDay(zone).toInstant()));
        }
        if (filters.to != null) {
            where.append(" and o.created_at<?");
            args.add(java.sql.Timestamp.from(
                    filters.to.plusDays(1).atStartOfDay(zone).toInstant()));
        }
        String sort =
                switch (filters.sort) {
                    case "oldest" -> "o.created_at asc";
                    case "total-desc" -> "o.total desc";
                    case "total-asc" -> "o.total asc";
                    default -> "o.created_at desc";
                };
        long total = db.queryForObject(
                "select count(*) from orders o join order_states st on st.id=o.id" + where, Long.class, args.toArray());
        int limit = Math.clamp(size, 1, 100);
        args.add(limit);
        args.add((long) Math.max(0, page) * limit);
        var rows = db.queryForList(FIELDS + where + " order by " + sort + ",o.id limit ? offset ?", args.toArray());
        return Map.of("items", rows, "total", total);
    }

    public void status(UUID order, String status) {
        log.info("Recording order transition orderId={} status={}", order, status);
        db.update("update orders set status=?,updated_at=now() where id=?", status, order);
        db.update(
                "insert into notifications(order_id,email,status) select id,email,status from orders where id=? on conflict do nothing",
                order);
    }
}
