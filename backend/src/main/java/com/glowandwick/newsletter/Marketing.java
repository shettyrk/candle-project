package com.glowandwick.newsletter;

import static org.springframework.http.HttpStatus.*;

import com.glowandwick.security.Owner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.OffsetDateTime;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.*;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
@Transactional
class Marketing {
    private final JdbcTemplate db;
    private final JavaMailSender mail;
    private final Owner owner;

    @Value("${MARKETING_MAIL_ENABLED:false}")
    boolean enabled;

    @Value("${STORE_URL:http://localhost:8080}")
    String origin;

    @Value("${MAIL_FROM:store@localhost}")
    String sender;

    Marketing(JdbcTemplate db, JavaMailSender mail, Owner owner) {
        this.db = db;
        this.mail = mail;
        this.owner = owner;
    }

    record Email(@NotBlank @jakarta.validation.constraints.Email @Size(max = 254) String email) {}

    record Token(@NotNull UUID token) {}

    record Preferences(boolean subscribe, boolean reminders) {}

    record Campaign(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Size(max = 180) @Pattern(regexp = "[^\\r\\n]+") String subject,
            @NotBlank @Size(max = 12000) String body,
            @NotNull OffsetDateTime sendAt,
            boolean active) {}

    private void subscribe(String email) {
        db.update("insert into newsletter_subscribers(email) values(?) on conflict do nothing", email);
        db.update(
                "insert into marketing_deliveries(subscriber_id,kind,source) select id,'CONFIRM','signup' from newsletter_subscribers where email=? and confirmed_at is null on conflict do nothing",
                email);
    }

    @PostMapping("/newsletter")
    void signup(@Valid @RequestBody Email f) {
        subscribe(f.email.strip().toLowerCase(Locale.ROOT));
    }

    @PostMapping("/newsletter/confirm")
    void confirm(@Valid @RequestBody Token f) {
        if (db.update(
                        "update newsletter_subscribers set confirmed_at=coalesce(confirmed_at,now()) where token=?",
                        f.token)
                == 0) throw new ResponseStatusException(NOT_FOUND, "Subscription unavailable");
    }

    @PostMapping("/newsletter/unsubscribe")
    void unsubscribe(@Valid @RequestBody Token f) {
        db.update("delete from newsletter_subscribers where token=?", f.token);
    }

    private String ownEmail() {
        return db.queryForObject("select email from users where id=?", String.class, owner.required());
    }

    @GetMapping("/account/preferences")
    Object preferences() {
        var row = db.queryForList(
                "select true subscribed,confirmed_at is not null confirmed,reminders from newsletter_subscribers where email=?",
                ownEmail());
        return row.isEmpty() ? Map.of("subscribed", false, "confirmed", false, "reminders", false) : row.getFirst();
    }

    @PutMapping("/account/preferences")
    void preferences(@RequestBody Preferences f) {
        String email = ownEmail();
        if (!f.subscribe) {
            db.update("delete from newsletter_subscribers where email=?", email);
            return;
        }
        subscribe(email);
        if (f.reminders
                && db.update(
                                "update newsletter_subscribers set reminders=true,confirmed_at=null,token=gen_random_uuid() where not reminders and email=?",
                                email)
                        > 0) {
            db.update(
                    "delete from marketing_deliveries where kind='CONFIRM' and subscriber_id=(select id from newsletter_subscribers where email=?)",
                    email);
            subscribe(email);
        } else if (!f.reminders) db.update("update newsletter_subscribers set reminders=false where email=?", email);
    }

    @GetMapping("/admin/campaigns")
    Object campaigns(@RequestParam(defaultValue = "0") int page) {
        return Map.of(
                "mailEnabled",
                enabled,
                "items",
                db.queryForList(
                        """
            select c.id,c.name,c.subject,c.body,c.send_at,c.active,c.queued_at,count(d.id) recipients,count(d.sent_at) sent
            from marketing_campaigns c left join marketing_deliveries d on d.campaign_id=c.id group by c.id order by c.id desc limit 50 offset ?
            """,
                        50L * Math.max(page, 0)));
    }

    @PostMapping("/admin/campaigns")
    void create(@Valid @RequestBody Campaign f) {
        db.update(
                "insert into marketing_campaigns(name,subject,body,send_at,active) values (?,?,?,?,?)",
                f.name,
                f.subject,
                f.body,
                f.sendAt,
                f.active);
    }

    @PutMapping("/admin/campaigns/{id}")
    void edit(@PathVariable long id, @Valid @RequestBody Campaign f) {
        if (db.update(
                        "update marketing_campaigns set name=?,subject=?,body=?,send_at=?,active=? where id=? and queued_at is null",
                        f.name,
                        f.subject,
                        f.body,
                        f.sendAt,
                        f.active,
                        id)
                != 1) throw new ResponseStatusException(CONFLICT, "Campaign has already been queued or is unavailable");
    }

    @Scheduled(fixedDelay = 60000)
    public void queue() {
        if (!enabled) return;
        for (long id : db.queryForList(
                "select id from marketing_campaigns where active and queued_at is null and send_at<=now() order by id limit 5 for update skip locked",
                Long.class)) {
            db.update(
                    "insert into marketing_deliveries(subscriber_id,kind,source,campaign_id) select id,'CAMPAIGN',?::text,? from newsletter_subscribers where confirmed_at is not null on conflict do nothing",
                    id,
                    id);
            db.update("update marketing_campaigns set queued_at=now() where id=?", id);
        }
        db.update(
                """
            insert into marketing_deliveries(subscriber_id,kind,source,cart_id,cart_updated)
            select s.id,'REMINDER',c.id||':'||extract(epoch from c.touched_at)::text,c.id,c.touched_at
            from newsletter_subscribers s join users u on u.email=s.email and u.active join carts c on c.owner_key='u:'||u.id
            where s.reminders and s.confirmed_at is not null and c.touched_at between now()-interval '7 days' and now()-interval '24 hours'
            and exists(select 1 from cart_items where cart_id=c.id) on conflict do nothing
            """);
    }

    @Scheduled(fixedDelay = 10000)
    public void deliver() {
        if (!enabled) return;
        for (var row : db.queryForList(
                """
            select d.id,d.kind,s.email,s.token,s.reminders,c.subject,c.body from marketing_deliveries d join newsletter_subscribers s on s.id=d.subscriber_id
            left join marketing_campaigns c on c.id=d.campaign_id left join carts bag on bag.id=d.cart_id
            where d.sent_at is null and d.attempts<10 and d.retry_at<=now() and (
             (d.kind='CONFIRM' and s.confirmed_at is null) or
             (d.kind='CAMPAIGN' and s.confirmed_at is not null and c.active) or
             (d.kind='REMINDER' and s.confirmed_at is not null and s.reminders and bag.touched_at=d.cart_updated
               and exists(select 1 from users u where u.email=s.email and u.active and bag.owner_key='u:'||u.id)
               and exists(select 1 from cart_items where cart_id=bag.id)))
            order by d.id limit 5 for update of s,d skip locked
            """)) {
            var m = new SimpleMailMessage();
            m.setFrom(sender);
            m.setTo((String) row.get("email"));
            String link = origin + "/newsletter/", token = "#" + row.get("token");
            String kind = (String) row.get("kind");
            m.setSubject(
                    switch (kind) {
                        case "CONFIRM" -> "Confirm your Glow & Wick subscription";
                        case "REMINDER" -> "Your Glow & Wick shopping bag";
                        default -> (String) row.get("subject");
                    });
            String body =
                    switch (kind) {
                        case "CONFIRM" ->
                            "Confirm your newsletter subscription"
                                    + (Boolean.TRUE.equals(row.get("reminders")) ? " and shopping-bag reminders" : "")
                                    + " here: " + link + "confirm" + token;
                        case "REMINDER" -> "Revisit the candles in your bag: " + origin + "/cart";
                        default -> (String) row.get("body");
                    };
            m.setText(body + "\n\nUnsubscribe: " + link + "unsubscribe" + token);
            try {
                mail.send(m);
                db.update("update marketing_deliveries set sent_at=now() where id=?", row.get("id"));
            } catch (MailException ex) {
                db.update(
                        "update marketing_deliveries set attempts=attempts+1,retry_at=now()+interval '5 minutes'*(attempts+1) where id=?",
                        row.get("id"));
            }
        }
    }
}
