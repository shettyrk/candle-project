package com.glowandwick.admin;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/delivery-zones")
class DeliveryZones {
    private final JdbcTemplate db;

    DeliveryZones(JdbcTemplate db) {
        this.db = db;
    }

    record Zone(
            @NotBlank @Pattern(regexp = "[1-9][0-9]{0,5}") String prefix,
            boolean enabled,
            @NotBlank @Size(max = 150) String estimate) {}

    @GetMapping
    Object zones() {
        return db.queryForList("select * from delivery_zones order by prefix");
    }

    @PostMapping
    void save(@Valid @RequestBody Zone z) {
        db.update(
                "insert into delivery_zones values (?,?,?) on conflict(prefix) do update set enabled=excluded.enabled,estimate=excluded.estimate",
                z.prefix,
                z.enabled,
                z.estimate);
    }
}
