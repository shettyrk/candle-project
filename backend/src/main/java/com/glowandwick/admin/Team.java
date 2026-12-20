package com.glowandwick.admin;

import com.glowandwick.auth.Auth;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Lets a signed-in administrator list administrators and create new ones. */
@RestController
@RequestMapping("/api/v1/admin/team")
public class Team {
    private final JdbcTemplate db;
    private final Auth auth;

    public Team(JdbcTemplate db, Auth auth) {
        this.db = db;
        this.auth = auth;
    }

    /** Same minimum length as the startup bootstrap administrator. */
    public record NewAdmin(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(min = 14, max = 72) String password) {}

    @GetMapping
    List<Map<String, Object>> administrators() {
        return db.queryForList(
                """
                select u.id, u.name, u.email, u.active, u.created_at as "createdAt"
                from users u
                where exists (select 1 from user_roles ur join roles r on r.id = ur.role_id
                              where ur.user_id = u.id and r.name = 'ADMIN')
                order by u.created_at
                """);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    Map<String, Object> create(@Valid @RequestBody NewAdmin body) {
        String email = body.email().strip().toLowerCase(Locale.ROOT);
        Integer existing = db.queryForObject("select count(*) from users where email = ?", Integer.class, email);
        if (existing != null && existing > 0)
            throw new ResponseStatusException(HttpStatus.CONFLICT, "An account with this email already exists");
        auth.create(body.name(), email, body.password(), "ADMIN");
        return db.queryForMap("select id, name, email from users where email = ?", email);
    }
}
