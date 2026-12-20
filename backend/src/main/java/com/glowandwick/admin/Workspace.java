package com.glowandwick.admin;

import static org.springframework.http.HttpStatus.NOT_FOUND;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
class Workspace {
    private final JdbcTemplate db;

    Workspace(JdbcTemplate db) {
        this.db = db;
    }

    private static final Map<String, String> REPORTS = Map.of(
            "payments", "select order_id,amount,currency,status,updated_at from payments order by updated_at desc",
            "refunds",
                    "select order_id,amount,reason,status,updated_at from refunds union all select order_id,amount,reason,status,updated_at from partial_refunds order by updated_at desc",
            "shipments", "select order_id,carrier,tracking_number,created_at from shipments order by created_at desc",
            "media",
                    "select p.name,i.url,i.position from product_images i join products p on p.id=i.product_id order by p.id,i.position",
            "reviews",
                    "select id,product_id,rating,title,comment,moderation,moderation_reason,created_at,(select string_agg(rr.reason,chr(10) order by rr.created_at) from review_reports rr where rr.review_id=reviews.id and rr.resolved_at is null) reports from reviews order by (exists(select 1 from review_reports rr where rr.review_id=reviews.id and rr.resolved_at is null)) desc,created_at desc",
            "audit-logs", "select actor_id,action,resource,created_at from audit_logs order by id desc",
            "notifications", "select order_id,status,attempts,sent_at,created_at from notifications order by id desc");

    @GetMapping("/admin/{report:payments|refunds|shipments|media|reviews|audit-logs|notifications}")
    Object report(@PathVariable String report, @RequestParam(defaultValue = "0") int page) {
        return db.queryForList(REPORTS.get(report) + " limit 50 offset ?", 50L * Math.max(0, page));
    }

    @GetMapping("/admin/customers/{id}")
    Object customer(@PathVariable long id) {
        return db.queryForMap("select id,email,name,active,support_notes,created_at from users where id=?", id);
    }

    @GetMapping("/admin/search")
    Object search(@RequestParam String q) {
        if (q.isBlank() || q.length() > 200) return List.of();
        String term = "%" + q + "%";
        return db.queryForList(
                """
                select name label,'/admin/products/'||id href from products where name ilike ?
                union all select email||' · '||id,'/admin/orders/'||id from orders where id::text ilike ? or email ilike ?
                union all select name||' · '||email,'/admin/customers/'||id from users where name ilike ? or email ilike ?
                order by label limit 20
                """,
                term,
                term,
                term,
                term,
                term);
    }

    @GetMapping("/admin/activity")
    Object activity() {
        return db.queryForList(
                "select status||' · '||order_id label,'/admin/orders/'||order_id href from notifications order by id desc limit 8");
    }

    @GetMapping("/collections")
    Object collections() {
        return db.queryForList(
                "select id,name,slug,description,banner,featured from published_collections order by featured desc,name");
    }

    @GetMapping("/admin/collections")
    Object adminCollections() {
        return db.queryForList(
                "select c.*,coalesce(string_agg(cp.product_id::text,',' order by cp.product_id),'') products from collections c left join collection_products cp on cp.collection_id=c.id group by c.id order by name");
    }

    record CollectionForm(
            @NotBlank @Size(max = 120) String name,
            @NotBlank @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*") String slug,
            @Size(max = 3000) String description,
            boolean active,
            @Size(max = 1000) @Pattern(regexp = "(?:https://[^\\s]+|/images/[^\\s]+)?") String banner,
            java.time.LocalDate startsOn,
            java.time.LocalDate endsOn,
            boolean featured,
            @NotNull @Size(max = 2000) Set<@Positive Long> products) {}

    @PostMapping("/admin/collections")
    @Transactional
    Object create(@Valid @RequestBody CollectionForm f) {
        Long id = db.queryForObject(
                "insert into collections(name,slug,description,active,banner,starts_on,ends_on,featured) values(?,?,?,?,?,?,?,?) returning id",
                Long.class,
                f.name,
                f.slug,
                Objects.toString(f.description, ""),
                f.active,
                f.banner,
                f.startsOn,
                f.endsOn,
                f.featured);
        members(id, f);
        return Map.of("id", id);
    }

    @PutMapping("/admin/collections/{id}")
    @Transactional
    void save(@PathVariable long id, @Valid @RequestBody CollectionForm f) {
        if (db.update(
                        "update collections set name=?,slug=?,description=?,active=?,banner=?,starts_on=?,ends_on=?,featured=? where id=?",
                        f.name,
                        f.slug,
                        Objects.toString(f.description, ""),
                        f.active,
                        f.banner,
                        f.startsOn,
                        f.endsOn,
                        f.featured,
                        id)
                == 0) throw new ResponseStatusException(NOT_FOUND);
        db.update("delete from collection_products where collection_id=?", id);
        members(id, f);
    }

    private void members(long id, CollectionForm f) {
        for (long product : f.products) db.update("insert into collection_products values(?,?)", id, product);
    }

    @DeleteMapping("/admin/collections/{id}")
    void remove(@PathVariable long id) {
        db.update("delete from collections where id=?", id);
    }

    @GetMapping("/content/{slug}")
    Object page(@PathVariable String slug) {
        return db.queryForList("select title,body from content_pages where slug=?", slug).stream()
                .findFirst()
                .orElseThrow(() -> new ResponseStatusException(NOT_FOUND));
    }

    @GetMapping("/admin/content")
    Object pages() {
        return db.queryForList(
                "select slug,draft_title title,draft_body body,updated_at from content_pages order by slug");
    }

    record Copy(@NotBlank @Size(max = 180) String title, @NotBlank @Size(max = 24000) String body, boolean publish) {}

    @PutMapping("/admin/content/{slug}")
    void copy(@PathVariable String slug, @Valid @RequestBody Copy f) {
        if (db.update(
                        "update content_pages set draft_title=?,draft_body=?,title=case when ? then ? else title end,body=case when ? then ? else body end,updated_at=now() where slug=?",
                        f.title,
                        f.body,
                        f.publish,
                        f.title,
                        f.publish,
                        f.body,
                        slug)
                == 0) throw new ResponseStatusException(NOT_FOUND);
    }

    record Decision(@NotBlank @Pattern(regexp = "PUBLISHED|REJECTED") String status, @Size(max = 1000) String reason) {}

    @PutMapping("/admin/reviews/{id}")
    @Transactional
    void moderate(@PathVariable long id, @Valid @RequestBody Decision f) {
        if (db.update("update reviews set moderation=?,moderation_reason=? where id=?", f.status, f.reason, id) == 0)
            throw new ResponseStatusException(NOT_FOUND);
        db.update("update review_reports set resolved_at=now() where review_id=? and resolved_at is null", id);
    }
}
