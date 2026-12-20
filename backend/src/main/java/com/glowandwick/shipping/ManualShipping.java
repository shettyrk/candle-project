package com.glowandwick.shipping;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
class ManualShipping implements ShippingProvider {
    private final JdbcTemplate db;

    ManualShipping(JdbcTemplate db) {
        this.db = db;
    }

    public Serviceability check(String pin) {
        if (pin != null && pin.matches("[1-9][0-9]{5}")) {
            var rows = db.queryForList(
                    "select enabled,estimate from delivery_zones where ? like prefix||'%' order by length(prefix) desc limit 1",
                    pin);
            if (!rows.isEmpty() && Boolean.TRUE.equals(rows.getFirst().get("enabled")))
                return new Serviceability(true, (String) rows.getFirst().get("estimate"));
        }
        return new Serviceability(false, "Delivery unavailable for this PIN code");
    }

    public void ship(UUID order, String courier, String reference, String url) {
        if (courier == null || courier.isBlank() || reference == null || reference.isBlank())
            throw new ResponseStatusException(BAD_REQUEST, "Carrier and tracking number are required");
        db.update(
                "insert into shipments(order_id,tracking_number,carrier,tracking_url) values(?,?,?,?)",
                order,
                reference,
                courier,
                url);
    }
}
