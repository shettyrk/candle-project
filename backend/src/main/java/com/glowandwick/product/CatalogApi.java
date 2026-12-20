package com.glowandwick.product;

import static org.springframework.http.HttpStatus.*;

import com.glowandwick.security.Owner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
public class CatalogApi {
    private final Catalog catalog;
    private final JdbcTemplate db;
    private final Owner owner;

    public CatalogApi(Catalog catalog, JdbcTemplate db, Owner owner) {
        this.catalog = catalog;
        this.db = db;
        this.owner = owner;
    }

    @GetMapping("/products")
    public Object list(@RequestParam Map<String, String> q) {
        return catalog.list(q);
    }

    @GetMapping("/admin/products")
    Object adminProducts(@RequestParam Map<String, String> q) {
        return catalog.list(q, true);
    }

    @GetMapping("/admin/products/{id}")
    Object adminProduct(@PathVariable long id) {
        return catalog.adminOne(id);
    }

    @GetMapping("/products/{key}")
    public Object product(@PathVariable String key) {
        return catalog.one(key);
    }

    @GetMapping("/categories")
    public Object categories() {
        return db.queryForList(
                "select id,name,slug,description,image,display_order from categories where active order by display_order,id");
    }

    @GetMapping("/wishlist")
    Object wishlist() {
        var items = catalog.wishlist(owner.key());
        return Map.of("items", items, "total", items.size());
    }

    record Selection(@Positive long productId) {}

    @PostMapping("/wishlist")
    @Transactional
    void save(@Valid @RequestBody Selection s) {
        String key = owner.key();
        db.update("insert into wishlists(owner_key) values (?) on conflict do nothing", key);
        db.update(
                "insert into wishlist_items select w.id,p.id from wishlists w,products p where w.owner_key=? and p.id=? and p.active on conflict do nothing",
                key,
                s.productId);
    }

    @DeleteMapping("/wishlist/{id}")
    void remove(@PathVariable long id) {
        db.update(
                "delete from wishlist_items where product_id=? and wishlist_id=(select id from wishlists where owner_key=?)",
                id,
                owner.key());
    }

    @GetMapping("/account/reviews")
    Object myReviews() {
        return db.queryForList(
                "select r.id,p.name,p.slug,r.rating,r.title,r.comment,r.moderation from reviews r join products p on p.id=r.product_id where r.user_id=? order by r.id desc",
                owner.required());
    }

    @DeleteMapping("/account/reviews/{id}")
    void deleteReview(@PathVariable long id) {
        db.update("delete from reviews where id=? and user_id=?", id, owner.required());
    }

    record Review(
            @Min(1) @Max(5) int rating, @NotBlank @Size(max = 3000) String comment, @Size(max = 150) String title) {}

    @GetMapping("/products/{id}/reviews")
    Object reviews(@PathVariable long id, @RequestParam(defaultValue = "0") int page) {
        var rows = db.queryForList(
                "select r.id,(r.user_id=?) as own,u.name,r.rating,r.title,r.comment,exists(select 1 from orders o join order_items oi on oi.order_id=o.id join product_variants v on v.id=oi.variant_id where v.product_id=r.product_id and o.user_id=r.user_id and o.status='DELIVERED') as \"verifiedPurchase\" from reviews r join users u on u.id=r.user_id where product_id=? and moderation='PUBLISHED' order by r.id desc limit 20 offset ?",
                owner.userId(),
                id,
                20L * Math.max(0, page));
        return Map.of(
                "items",
                rows,
                "total",
                db.queryForObject(
                        "select count(*) from reviews where product_id=? and moderation='PUBLISHED'", Long.class, id));
    }

    record Report(@NotBlank @Size(max = 1000) String reason) {}

    @PostMapping("/reviews/{id}/reports")
    @Transactional
    void report(@PathVariable long id, @Valid @RequestBody Report report) {
        long reporter = owner.required();
        var eligible = db.queryForList(
                "select id from reviews where id=? and moderation='PUBLISHED' and user_id<>? for update",
                Long.class,
                id,
                reporter);
        if (eligible.isEmpty()) throw new ResponseStatusException(NOT_FOUND, "Review unavailable for reporting");
        db.update(
                "insert into review_reports(review_id,reporter_id,reason) values(?,?,?) on conflict do nothing",
                id,
                reporter,
                report.reason.strip());
    }

    @PostMapping("/products/{id}/reviews")
    void review(@PathVariable long id, @Valid @RequestBody Review r) {
        long uid = owner.required();
        if (!Boolean.TRUE.equals(db.queryForObject(
                "select exists(select 1 from orders o join order_items oi on oi.order_id=o.id join product_variants v on v.id=oi.variant_id where o.user_id=? and o.status='DELIVERED' and v.product_id=?)",
                Boolean.class,
                uid,
                id))) throw new ResponseStatusException(FORBIDDEN, "Reviews are available after delivery");
        db.update(
                "insert into reviews(product_id,user_id,rating,comment,title) values (?,?,?,?,?) on conflict(product_id,user_id) do update set rating=excluded.rating,comment=excluded.comment,title=excluded.title,moderation='PENDING',moderation_reason=null",
                id,
                uid,
                r.rating,
                r.comment,
                Objects.toString(r.title, ""));
    }
}
