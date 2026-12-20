package com.glowandwick.product;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.server.ResponseStatusException;

@Repository
public class Catalog {
    private final JdbcTemplate db;
    private final ObjectMapper json;

    public Catalog(JdbcTemplate db, ObjectMapper json) {
        this.db = db;
        this.json = json;
    }

    private static final String FIELDS =
            """
 select exists(select 1 from customizable_products cp where cp.product_id=catalog.id) customizable,(select coalesce(jsonb_object_agg(attribute,value),'{}'::jsonb)::text from (select attribute,value from product_specifications where product_id=catalog.id and not exists(select 1 from product_term_links l join product_terms t on t.id=l.term_id where l.product_id=catalog.id and attribute=case when t.kind='FAMILY' then 'Fragrance family' else 'Tags' end) union all select case when kind='FAMILY' then 'Fragrance family' else 'Tags' end,string_agg(t.name,', ' order by t.name) from product_term_links l join product_terms t on t.id=l.term_id where l.product_id=catalog.id group by kind) specs) specifications,(select coalesce(jsonb_agg(alt_text order by position,id),'[]'::jsonb)::text from product_images where product_id=catalog.id) as "altText",id,slug,name,description,category,category_id as "categoryId",fragrance,wax_type as "waxType",burn_time as "burnTime",weight,dimensions,price,compare_price as "comparePrice",stock,image,images::text,variants::text,rating,featured,seo_title as "seoTitle",seo_description as "seoDescription" from catalog
 """;
    private static final String ADMIN_FIELDS = FIELDS.replace(
                    "variants::text",
                    """
       (select coalesce(jsonb_agg(jsonb_build_object('id',v.id,'name',v.name,'price',v.price,'sku',v.sku,'size',v.size_label,'weight',v.weight_label,'originalPrice',v.original_price,'image',v.image_url,'costPrice',v.cost_price,'lowStockThreshold',i.low_stock_threshold,'stock',i.stock) order by v.price,v.id),'[]'::jsonb)::text
        from product_variants v join inventory i on i.variant_id=v.id where v.product_id=catalog.id and v.active) variants
       """)
            .replace(" from catalog", " ,(select p.status from products p where p.id=catalog.id) status from catalog");

    public Map<String, Object> adminOne(long id) {
        return decode(db.queryForMap(ADMIN_FIELDS + " where id=?", id));
    }

    private Map<String, Object> decode(Map<String, Object> p) {
        try {
            for (String k : List.of("images", "variants", "specifications", "altText"))
                p.put(k, json.readTree((String) p.get(k)));
            return p;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public Map<String, Object> one(String key) {
        return decode(db.queryForMap(FIELDS + " where active and (id::text=? or slug=?)", key, key));
    }

    public List<Map<String, Object>> wishlist(String key) {
        return db
                .queryForList(
                        FIELDS
                                + " where active and id in (select w.product_id from wishlist_items w join wishlists l on l.id=w.wishlist_id where l.owner_key=?) order by name",
                        key)
                .stream()
                .map(this::decode)
                .toList();
    }

    public Map<String, Object> list(Map<String, String> q) {
        return list(q, false);
    }

    public Map<String, Object> list(Map<String, String> q, boolean admin) {
        var where = new StringBuilder(admin ? " where true " : " where active ");
        var args = new ArrayList<Object>();
        if (admin && q.containsKey("status") && !q.get("status").isBlank()) {
            where.append(" and exists(select 1 from products p where p.id=catalog.id and p.status=?)");
            args.add(q.get("status"));
        }
        if (admin) {
            where.append(
                    switch (q.getOrDefault("stock", "")) {
                        case "OUT" -> " and coalesce(stock,0)=0";
                        case "AVAILABLE" -> " and stock>0";
                        case "LOW" ->
                            " and exists(select 1 from product_variants v join inventory i on i.variant_id=v.id where v.product_id=catalog.id and v.active and i.stock-i.reserved between 1 and i.low_stock_threshold)";
                        default -> "";
                    });
        }
        Map<String, String> filters = Map.of(
                "collection",
                "exists(select 1 from collection_products cp join " + (admin ? "collections" : "published_collections")
                        + " c on c.id=cp.collection_id where cp.product_id=catalog.id and c.slug=?)",
                "category",
                "category_slug=?",
                "fragrance",
                "fragrance ilike ?",
                "waxType",
                "wax_type ilike ?",
                "size",
                "exists(select 1 from product_variants pv where pv.product_id=catalog.id and pv.active and concat_ws(' ',pv.name,pv.size_label) ilike ?)",
                "q",
                "concat_ws(' ',name,description,fragrance) ilike ?",
                "minPrice",
                "price>=?",
                "maxPrice",
                "price<=?",
                "rating",
                "rating>=?");
        try {
            filters.forEach((key, condition) -> {
                String val = q.get(key);
                if (val != null && !val.isBlank()) {
                    where.append(" and ").append(condition);
                    args.add(
                            switch (key) {
                                case "minPrice", "maxPrice", "rating" -> new BigDecimal(val);
                                case "q", "fragrance", "waxType", "size" -> "%" + val + "%";
                                default -> val;
                            });
                }
            });
            if ("true".equals(q.get("available"))) where.append(" and stock>0");
            if ("true".equals(q.get("featured"))) where.append(" and featured");
            var order =
                    switch (q.getOrDefault("sort", "featured")) {
                        case "price-asc" -> "price";
                        case "price-desc" -> "price desc";
                        case "newest" -> "created_at desc,id desc";
                        case "best-selling" -> "sold desc,featured desc";
                        case "popularity" -> "rating desc,sold desc";
                        default -> "featured desc";
                    };
            long count = db.queryForObject("select count(*) from catalog" + where, Long.class, args.toArray());
            int limit = Math.clamp(Integer.parseInt(q.getOrDefault("limit", "24")), 1, 100);
            args.add(limit);
            args.add((long) limit * Math.max(0, Integer.parseInt(q.getOrDefault("page", "0"))));
            return Map.of(
                    "total",
                    count,
                    "items",
                    db
                            .queryForList(
                                    (admin ? ADMIN_FIELDS : FIELDS) + where + " order by " + order
                                            + ",id limit ? offset ?",
                                    args.toArray())
                            .stream()
                            .map(this::decode)
                            .toList());
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(BAD_REQUEST, "Invalid numeric filter");
        }
    }
}
