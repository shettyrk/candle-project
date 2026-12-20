package com.glowandwick.admin;

import jakarta.servlet.http.HttpServletResponse;
import java.io.*;
import java.sql.*;
import java.util.Map;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/exports")
class ReportDownloads {
    private static final Map<String, String> QUERIES = Map.of(
            "products",
                    "select p.id,p.name,p.slug,p.status,c.name as category,v.sku,v.name as variant,v.price,i.stock,i.reserved from products p join categories c on c.id=p.category_id join product_variants v on v.product_id=p.id join inventory i on i.variant_id=v.id order by p.id,v.id",
            "inventory",
                    "select v.sku,p.name,v.name as variant,i.stock,i.reserved,i.stock-i.reserved as available,i.low_stock_threshold from inventory i join product_variants v on v.id=i.variant_id join products p on p.id=v.product_id order by v.id",
            "orders",
                    "select o.id,o.created_at,st.order_status,st.payment_status,st.fulfillment_status,o.subtotal,o.discount,o.shipping,o.tax,o.total,o.currency from orders o join order_states st on st.id=o.id order by o.created_at,o.id");
    private final JdbcTemplate db;

    ReportDownloads(JdbcTemplate db) {
        this.db = db;
    }

    @GetMapping(value = "/{kind:products|inventory|orders}", produces = "text/csv")
    @Transactional(readOnly = true)
    void export(@PathVariable String kind, HttpServletResponse response) throws IOException {
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader("Content-Disposition", "attachment; filename=" + kind + ".csv");
        response.setHeader("Cache-Control", "no-store");
        var out = response.getWriter();
        db.execute((ConnectionCallback<Void>) connection -> {
            try (var statement = connection.prepareStatement(QUERIES.get(kind))) {
                statement.setFetchSize(500);
                try (var rows = statement.executeQuery()) {
                    var meta = rows.getMetaData();
                    int columns = meta.getColumnCount();
                    var line = new String[columns];
                    for (int i = 0; i < columns; i++) line[i] = field(meta.getColumnLabel(i + 1));
                    out.print(String.join(",", line) + "\r\n");
                    while (rows.next()) {
                        for (int i = 0; i < columns; i++) line[i] = field(rows.getString(i + 1));
                        out.print(String.join(",", line) + "\r\n");
                    }
                }
            }
            return null;
        });
    }

    static String field(String value) {
        if (value == null) return "\"\"";
        var stripped = value.stripLeading();
        if (!stripped.isEmpty() && "=+-@".indexOf(stripped.charAt(0)) >= 0) value = "'" + value;
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
