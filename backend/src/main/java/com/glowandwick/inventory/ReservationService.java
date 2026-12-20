package com.glowandwick.inventory;

import static org.springframework.http.HttpStatus.CONFLICT;

import com.glowandwick.checkout.CheckoutModels.Line;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ReservationService {
    private final JdbcTemplate db;

    public ReservationService(JdbcTemplate db) {
        this.db = db;
    }

    public void reserve(UUID order, Line item) {
        int changed = db.update(
                "update inventory set reserved=reserved+? where variant_id=? and stock-reserved>=?",
                item.quantity(),
                item.variantId(),
                item.quantity());
        if (changed != 1) throw new ResponseStatusException(CONFLICT, "Insufficient inventory for " + item.name());
        log(order, item.variantId(), 0, item.quantity(), "RESERVATION");
    }

    public void settle(UUID order, boolean delivered) {
        var state = db.queryForObject("select stock_state from orders where id=? for update", String.class, order);
        if (!"RESERVED".equals(state)) return;
        db.query(
                "select variant_id,quantity from order_items where order_id=? order by variant_id",
                rs -> {
                    long variant = rs.getLong(1);
                    int quantity = rs.getInt(2);
                    int stockDelta = delivered ? -quantity : 0;
                    if (db.update(
                                    "update inventory set reserved=reserved-?,stock=stock+? where variant_id=? and reserved>=?",
                                    quantity,
                                    stockDelta,
                                    variant,
                                    quantity)
                            != 1) throw new IllegalStateException("Inventory reservation mismatch");
                    log(order, variant, stockDelta, -quantity, delivered ? "DELIVERED" : "RELEASE");
                },
                order);
        db.update("update orders set stock_state=? where id=?", delivered ? "SOLD" : "RELEASED", order);
    }

    private void log(UUID order, long variant, int stock, int reserved, String reason) {
        db.update(
                "insert into inventory_transactions(variant_id,order_id,stock_delta,reserved_delta,reason) values (?,?,?,?,?)",
                variant,
                order,
                stock,
                reserved,
                reason);
    }
}
