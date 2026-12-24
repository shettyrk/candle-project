package com.glowandwick.auth;

import static org.springframework.http.HttpStatus.*;

import com.glowandwick.security.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
@Transactional
public class Auth {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(Auth.class);
    private final Identities users;
    private final JdbcTemplate db;
    private final BCryptPasswordEncoder hash;
    private final Tokens tokens;
    private final Owner owner;
    private final JavaMailSender mail;

    @Value("${STORE_URL:http://localhost:8080}")
    String origin;

    @Value("${MAIL_FROM:store@localhost}")
    String sender;

    public Auth(
            Identities users,
            JdbcTemplate db,
            BCryptPasswordEncoder hash,
            Tokens tokens,
            Owner owner,
            JavaMailSender mail) {
        this.users = users;
        this.db = db;
        this.hash = hash;
        this.tokens = tokens;
        this.owner = owner;
        this.mail = mail;
    }

    public record Login(@Email @NotBlank @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}

    public record Register(
            @Email @NotBlank @Size(max = 254) String email,
            @Size(min = 10, max = 72) @NotBlank String password,
            @NotBlank @Size(max = 100) String name) {}

    public record Refresh(@NotBlank @Size(max = 128) String refreshToken) {}

    public record Reset(@NotBlank @Size(max = 128) String token, @NotBlank @Size(min = 10, max = 72) String password) {}

    public record EmailInput(@NotBlank @Email @Size(max = 254) String email) {}

    public record Change(@NotBlank String currentPassword, @Size(min = 10, max = 72) @NotBlank String newPassword) {}

    public record Name(@NotBlank @Size(max = 100) String name) {}

    static String normalize(String email) {
        return email.strip().toLowerCase(Locale.ROOT);
    }

    private String encode(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72)
            throw new ResponseStatusException(BAD_REQUEST, "Password exceeds 72 bytes");
        return hash.encode(password);
    }

    public Identity create(String name, String email, String pass, String role) {
        Identity u = users.saveAndFlush(new Identity(name.strip(), normalize(email), encode(pass)));
        db.update("insert into user_roles select ?,id from roles where name=?", u.id, role);
        return u;
    }

    private String token(Identity u, String purpose, UUID family) {
        String raw = Tokens.opaque();
        var lifetime = purpose.equals("RESET") ? java.time.Duration.ofMinutes(20) : java.time.Duration.ofDays(30);
        var expires = java.sql.Timestamp.from(java.time.Instant.now().plus(lifetime));
        db.update(
                "insert into auth_tokens(token_hash,user_id,purpose,family,expires_at,consumed) values (?,?,?,?,?,false)",
                Tokens.digest(raw),
                u.id,
                purpose,
                family,
                expires);
        return raw;
    }

    private Map<String, Object> session(Identity u, UUID family) {
        var session = new LinkedHashMap<>(identity(u));
        session.put("accessToken", tokens.access(u.id, u.securityVersion, family));
        session.put("expiresIn", 900);
        session.put("tokenType", "Bearer");
        session.put("refreshToken", token(u, "REFRESH", family));
        return session;
    }

    private Map<String, Object> identity(Identity u) {
        List<String> roles = db.queryForList(
                "select r.name from roles r join user_roles ur on ur.role_id=r.id where ur.user_id=? order by r.name",
                String.class,
                u.id);
        String[] names = u.name.strip().split("\\s+", 2);
        return Map.of(
                "id",
                u.id,
                "name",
                u.name,
                "firstName",
                names[0],
                "lastName",
                names.length > 1 ? names[1] : "",
                "email",
                u.email,
                "roles",
                roles,
                "role",
                roles.contains("ADMIN") ? "ADMIN" : "CUSTOMER",
                "accountStatus",
                u.active ? "ACTIVE" : "INACTIVE");
    }

    @GetMapping("/auth/me")
    Map<String, Object> me() {
        return identity(users.findById(owner.required()).filter(u -> u.active).orElseThrow(Auth::invalid));
    }

    @GetMapping("/auth/sessions")
    Object sessions() {
        return db.queryForList(
                "select family as id,max(expires_at) as expires from auth_tokens where user_id=? and purpose='REFRESH' and not consumed and expires_at>current_timestamp group by family order by expires desc",
                owner.required());
    }

    @DeleteMapping("/auth/sessions/{family}")
    void revoke(@PathVariable UUID family) {
        db.update(
                "delete from auth_tokens where family=? and user_id=? and purpose='REFRESH'", family, owner.required());
    }

    Map<String, Object> register(@Valid @RequestBody Register r) {
        return session(create(r.name, r.email, r.password, "CUSTOMER"), UUID.randomUUID());
    }

    Map<String, Object> login(@Valid @RequestBody Login r) {
        var u = users.findByEmail(normalize(r.email))
                .filter(v -> v.active && hash.matches(r.password, v.passwordHash))
                .orElseThrow(Auth::invalid);
        return session(u, UUID.randomUUID());
    }

    static ResponseStatusException invalid() {
        return new ResponseStatusException(UNAUTHORIZED, "Invalid or expired credentials");
    }

    @Transactional(noRollbackFor = ResponseStatusException.class)
    Map<String, Object> refresh(@Valid @RequestBody Refresh r) {
        var t = lookup(r.refreshToken, "REFRESH");
        if (Boolean.TRUE.equals(t.get("consumed"))) {
            db.update("delete from auth_tokens where family=?", t.get("family"));
            throw invalid();
        }
        var u = users.findById((Long) t.get("user_id")).filter(v -> v.active).orElseThrow(Auth::invalid);
        db.update("update auth_tokens set consumed=true where token_hash=?", Tokens.digest(r.refreshToken));
        return session(u, (UUID) t.get("family"));
    }

    private Map<String, Object> lookup(String token, String purpose) {
        return db
                .queryForList(
                        "select * from auth_tokens where token_hash=? and purpose=? and expires_at>now() for update",
                        Tokens.digest(token),
                        purpose)
                .stream()
                .findFirst()
                .orElseThrow(Auth::invalid);
    }

    void logout(@Valid @RequestBody Refresh r) {
        db.update(
                "delete from auth_tokens where family=(select family from auth_tokens where token_hash=?)",
                Tokens.digest(r.refreshToken));
    }

    @PostMapping("/auth/forgot-password")
    void forgot(@Valid @RequestBody EmailInput e) {
        users.findByEmail(normalize(e.email)).filter(u -> u.active).ifPresent(u -> {
            String raw = token(u, "RESET", UUID.randomUUID());
            var m = new SimpleMailMessage();
            m.setFrom(sender);
            m.setTo(u.email);
            m.setSubject("Reset your Glow & Wick password");
            m.setText(origin + "/reset-password?token=" + raw);
            try {
                mail.send(m);
            } catch (MailException failure) {
                // Answer as for an unknown address: an error here would reveal that the account exists.
                log.error("Password reset email could not be sent", failure);
            }
        });
    }

    @PostMapping("/auth/reset-password")
    void reset(@Valid @RequestBody Reset r) {
        var t = lookup(r.token, "RESET");
        setPassword(users.findById((Long) t.get("user_id")).orElseThrow(Auth::invalid), r.password);
    }

    @PostMapping({"/account/password", "/auth/change-password"})
    void change(@Valid @RequestBody Change r) {
        var u = users.findById(owner.required()).orElseThrow();
        if (!hash.matches(r.currentPassword, u.passwordHash)) throw invalid();
        setPassword(u, r.newPassword);
    }

    private void setPassword(Identity u, String pass) {
        u.passwordHash = encode(pass);
        u.securityVersion++;
        db.update("delete from auth_tokens where user_id=?", u.id);
    }

    @GetMapping("/account")
    Map<String, Object> profile() {
        return db.queryForMap(
                "select id,name,email,created_at as \"createdAt\" from users where id=?", owner.required());
    }

    @PutMapping("/account")
    void profile(@Valid @RequestBody Name r) {
        db.update("update users set name=?,updated_at=now() where id=?", r.name, owner.required());
    }
}
