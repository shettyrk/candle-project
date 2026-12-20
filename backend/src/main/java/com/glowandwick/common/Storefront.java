package com.glowandwick.common;

import com.glowandwick.checkout.CheckoutModels.Address;
import com.glowandwick.security.Owner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.HtmlUtils;

@RestController
public class Storefront {
    private final Owner owner;
    private final JdbcTemplate db;
    private final com.glowandwick.shipping.ShippingProvider shipping;

    public Storefront(Owner owner, JdbcTemplate db, com.glowandwick.shipping.ShippingProvider shipping) {
        this.owner = owner;
        this.db = db;
        this.shipping = shipping;
    }

    record Message(
            @NotBlank @Size(max = 100) String name,
            @Email @NotBlank @Size(max = 254) String email,
            @Size(min = 5, max = 3000) @NotBlank String message,
            @Pattern(regexp = "GENERAL|WEDDING|CORPORATE|BULK|ORDER_SUPPORT") String topic) {}

    @GetMapping("/api/v1/account/addresses")
    Object addresses() {
        return db.queryForList(
                "select id,name,line1,line2,city,state,pin,phone from addresses where user_id=? order by id desc",
                owner.required());
    }

    @PostMapping("/api/v1/account/addresses")
    void add(@Valid @RequestBody Address a) {
        db.update(
                "insert into addresses(user_id,name,line1,line2,city,state,pin,phone) values (?,?,?,?,?,?,?,?)",
                owner.required(),
                a.name(),
                a.line1(),
                Objects.toString(a.line2(), ""),
                a.city(),
                a.state(),
                a.pin(),
                a.phone());
    }

    @DeleteMapping("/api/v1/account/addresses/{id}")
    void delete(@PathVariable long id) {
        db.update("delete from addresses where id=? and user_id=?", id, owner.required());
    }

    @PostMapping("/api/v1/contact")
    void contact(@Valid @RequestBody Message m) {
        db.update(
                "insert into contact_messages(name,email,message,topic) values (?,?,?,?)",
                m.name,
                m.email,
                m.message,
                Objects.toString(m.topic, "GENERAL"));
    }

    @GetMapping("/api/v1/shipping/check")
    Object pin(@RequestParam String pin) {
        return shipping.check(pin);
    }

    @Value("${STORE_URL:http://localhost:8080}")
    String origin;

    @GetMapping(value = "/sitemap.xml", produces = "application/xml")
    String sitemap() {
        var urls = new ArrayList<>(List.of("/", "/shop", "/about", "/contact", "/candle-care", "/fragrance-guide"));
        urls.addAll(db.queryForList("select '/collections/'||slug from published_collections", String.class));
        urls.addAll(db.queryForList("select '/products/'||slug from products where active", String.class));
        var xml = new StringBuilder("<urlset xmlns=\"http://www.sitemaps.org/schemas/sitemap/0.9\">");
        urls.forEach(s -> xml.append("<url><loc>")
                .append(HtmlUtils.htmlEscape(origin + s))
                .append("</loc></url>"));
        return xml.append("</urlset>").toString();
    }
}
