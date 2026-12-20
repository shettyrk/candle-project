package com.glowandwick.admin;

import static org.springframework.http.HttpStatus.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin")
@Transactional
public class ProductManagement {
    private final JdbcTemplate db;
    private final com.glowandwick.security.Owner owner;

    public ProductManagement(JdbcTemplate db, com.glowandwick.security.Owner owner) {
        this.db = db;
        this.owner = owner;
    }

    public record Variant(
            Long id,
            @NotBlank @Size(max = 100) String name,
            @Positive @NotNull @Digits(integer = 10, fraction = 2) BigDecimal price,
            @Min(0) int stock,
            @Min(0) Integer originalStock,
            @Pattern(regexp = "[a-zA-Z0-9_.-]{1,80}") String sku,
            @Size(max = 100) String size,
            @Size(max = 100) String weight,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal originalPrice,
            @PositiveOrZero @Digits(integer = 10, fraction = 2) BigDecimal costPrice,
            @PositiveOrZero Integer lowStockThreshold,
            @Size(max = 1000) String image) {}

    public record Product(
            @Pattern(regexp = "[a-z0-9]+(?:-[a-z0-9]+)*") @NotBlank @Size(max = 140) String slug,
            @NotBlank @Size(max = 160) String name,
            @NotBlank @Size(max = 5000) String description,
            @Positive long categoryId,
            @NotBlank String fragrance,
            @NotBlank String waxType,
            String burnTime,
            String weight,
            String dimensions,
            @PositiveOrZero BigDecimal comparePrice,
            @Pattern(regexp = "ACTIVE|DRAFT|ARCHIVED") String status,
            boolean featured,
            boolean customizable,
            String seoTitle,
            String seoDescription,
            @Size(max = 16)
                    Map<
                                    @Pattern(
                                            regexp =
                                                    "Short description|Fragrance family|Top notes|Middle notes|Base notes|Wick type|Ingredients|Care instructions|Safety instructions|Tags")
                                    String,
                                    @Size(max = 3000) String>
                            specifications,
            @Size(max = 12) List<@Size(max = 200) String> altText,
            @NotEmpty @Size(max = 12)
                    List<@Pattern(regexp = "(?:/images/[a-zA-Z0-9._-]+|https://[^\\s]+)") String> images,
            @NotEmpty @Size(max = 32) List<@Valid Variant> variants) {}

    @PostMapping("/products")
    Object create(@Valid @RequestBody Product p) {
        Long id = db.queryForObject(
                "insert into products(slug,name,description,category_id,fragrance,wax_type,burn_time,weight,dimensions,compare_price,featured,seo_title,seo_description) values (?,?,?,?,?,?,?,?,?,?,?,?,?) returning id",
                Long.class,
                fields(p));
        details(id, p);
        return Map.of("id", id);
    }

    private Object[] fields(Product p) {
        return new Object[] {
            p.slug,
            p.name,
            p.description,
            p.categoryId,
            p.fragrance,
            p.waxType,
            Objects.toString(p.burnTime, ""),
            Objects.toString(p.weight, ""),
            Objects.toString(p.dimensions, ""),
            p.comparePrice,
            p.featured,
            p.seoTitle,
            p.seoDescription
        };
    }

    @PutMapping("/products/{id}")
    void update(@PathVariable long id, @Valid @RequestBody Product p) {
        var args = new ArrayList<>(Arrays.asList(fields(p)));
        args.add(id);
        if (db.update(
                        "update products set slug=?,name=?,description=?,category_id=?,fragrance=?,wax_type=?,burn_time=?,weight=?,dimensions=?,compare_price=?,featured=?,seo_title=?,seo_description=?,updated_at=now() where id=?",
                        args.toArray())
                == 0) throw new ResponseStatusException(NOT_FOUND);
        details(id, p);
    }

    private void details(long id, Product p) {
        if (p.status != null)
            db.update("update products set status=?, active=? where id=?", p.status, p.status.equals("ACTIVE"), id);
        if (p.customizable) db.update("insert into customizable_products values (?) on conflict do nothing", id);
        else db.update("delete from customizable_products where product_id=?", id);
        db.update("delete from product_images where product_id=?", id);
        if (p.specifications != null) {
            db.update("delete from product_specifications where product_id=?", id);
            p.specifications.forEach((attribute, value) -> {
                if (value != null && !value.isBlank())
                    db.update("insert into product_specifications values(?,?,?)", id, attribute, value.strip());
            });
        }
        int pos = 0;
        for (var url : p.images) {
            String alt = p.altText != null && pos < p.altText.size() ? Objects.toString(p.altText.get(pos), "") : "";
            db.update(
                    "insert into product_images(product_id,url,position,alt_text) values (?,?,?,?)",
                    id,
                    url,
                    pos++,
                    alt);
        }
        var retained = new HashSet<Long>();
        for (var v : p.variants) {
            Long variant = v.id;
            if (variant == null) {
                variant = db.queryForObject(
                        "insert into product_variants(product_id,name,price) values (?,?,?) returning id",
                        Long.class,
                        id,
                        v.name,
                        v.price);
                db.update("insert into inventory(variant_id,stock) values (?,0)", variant);
            } else if (db.update(
                            "update product_variants set name=?,price=? where id=? and product_id=?",
                            v.name,
                            v.price,
                            variant,
                            id)
                    == 0) throw new ResponseStatusException(BAD_REQUEST, "Unknown variant");
            if (v.image != null && !v.image.isBlank() && !p.images.contains(v.image))
                throw new ResponseStatusException(BAD_REQUEST, "Select a variant image from the product gallery");
            db.update(
                    "update product_variants set sku=coalesce(?,sku),size_label=?,weight_label=?,original_price=?,cost_price=?,image_url=? where id=?",
                    v.sku,
                    v.size,
                    v.weight,
                    v.originalPrice,
                    v.costPrice,
                    v.image,
                    variant);
            if (v.lowStockThreshold != null)
                db.update(
                        "update inventory set low_stock_threshold=? where variant_id=?", v.lowStockThreshold, variant);
            retained.add(variant);
            int old = db.queryForObject(
                    "select stock from inventory where variant_id=? for update", Integer.class, variant);
            if (v.originalStock != null && old != v.originalStock && v.stock != v.originalStock)
                throw new ResponseStatusException(
                        CONFLICT, "Stock changed. Reload the product before changing quantity.");
            if (old != v.stock && (v.originalStock == null || v.stock != v.originalStock)) {
                db.update("update inventory set stock=? where variant_id=?", v.stock, variant);
                db.update(
                        "insert into inventory_transactions(variant_id,stock_delta,reason,actor_id,previous_stock,new_stock) values (?,?,'ADMIN_ADJUSTMENT',?,?,?)",
                        variant,
                        v.stock - old,
                        owner.required(),
                        old,
                        v.stock);
            }
        }
        for (long oldId :
                db.queryForList("select id from product_variants where product_id=? and active", Long.class, id)) {
            if (!retained.contains(oldId)) db.update("update product_variants set active=false where id=?", oldId);
        }
    }

    record Publication(
            @NotNull @Size(min = 1, max = 100) Set<@NotNull @Positive Long> ids,
            @NotBlank @Pattern(regexp = "ACTIVE|ARCHIVED") String status) {}

    @PostMapping("/products/publication")
    void publish(@Valid @RequestBody Publication f) {
        for (long id : new TreeSet<>(f.ids))
            if (db.update(
                            "update products set active=?,status=?,updated_at=now() where id=?",
                            "ACTIVE".equals(f.status),
                            f.status,
                            id)
                    != 1) throw new ResponseStatusException(NOT_FOUND, "Unknown product");
    }

    @DeleteMapping("/products/{id}")
    void archive(@PathVariable long id) {
        db.update("update products set active=false,status='ARCHIVED',updated_at=now() where id=?", id);
    }

    record Category(
            @NotBlank @Size(max = 100) String name,
            @NotBlank @Pattern(regexp = "[a-z0-9-]+") String slug,
            @Size(max = 3000) String description,
            @Size(max = 1000) @Pattern(regexp = "(?:https://[^\\s]+|/images/[^\\s]+)?") String image,
            Integer displayOrder,
            Boolean active) {}

    @GetMapping("/categories")
    Object adminCategories() {
        return db.queryForList("select * from categories order by display_order,id");
    }

    @PostMapping("/categories")
    void category(@Valid @RequestBody Category c) {
        db.update(
                "insert into categories(name,slug,description,image,display_order,active) values (?,?,?,?,?,?)",
                c.name,
                c.slug,
                Objects.toString(c.description, ""),
                c.image,
                Objects.requireNonNullElse(c.displayOrder, 0),
                !Boolean.FALSE.equals(c.active));
    }

    @PutMapping("/categories/{id}")
    void editCategory(@PathVariable long id, @Valid @RequestBody Category c) {
        if (db.update(
                        "update categories set name=?,slug=?,description=coalesce(?,description),image=coalesce(?,image),display_order=coalesce(?,display_order),active=coalesce(?,active) where id=?",
                        c.name,
                        c.slug,
                        c.description,
                        c.image,
                        c.displayOrder,
                        c.active,
                        id)
                == 0) throw new ResponseStatusException(NOT_FOUND);
    }

    @DeleteMapping("/categories/{id}")
    void deleteCategory(@PathVariable long id) {
        db.update("delete from categories where id=?", id);
    }

    @GetMapping("/inventory")
    Object inventory(@RequestParam(defaultValue = "0") int page) {
        return db.queryForList(
                "select p.name,v.name variant,v.sku,i.low_stock_threshold,i.variant_id,i.stock,i.reserved,i.stock-i.reserved available from inventory i join product_variants v on v.id=i.variant_id join products p on p.id=v.product_id where p.active and v.active order by available,v.id limit 50 offset ?",
                50L * Math.max(0, page));
    }

    record Adjustment(@Positive long variantId, @NotNull Integer delta, @NotBlank @Size(max = 240) String reason) {}

    @PostMapping("/inventory/adjustments")
    void adjust(@Valid @RequestBody Adjustment a) {
        var row = db.queryForMap("select stock,reserved from inventory where variant_id=? for update", a.variantId);
        int old = (int) row.get("stock");
        long next = (long) old + a.delta;
        if (a.delta == 0 || next < (int) row.get("reserved") || next > Integer.MAX_VALUE)
            throw new ResponseStatusException(CONFLICT, "Adjustment exceeds available stock");
        db.update("update inventory set stock=? where variant_id=?", next, a.variantId);
        db.update(
                "insert into inventory_transactions(variant_id,stock_delta,reason,actor_id,previous_stock,new_stock) values(?,?,?,?,?,?)",
                a.variantId,
                a.delta,
                a.reason,
                owner.required(),
                old,
                next);
    }

    @GetMapping("/inventory/history")
    Object history(@RequestParam(defaultValue = "0") int page) {
        return db.queryForList(
                "select * from inventory_transactions order by id desc limit 50 offset ?", 50L * Math.max(0, page));
    }
}
