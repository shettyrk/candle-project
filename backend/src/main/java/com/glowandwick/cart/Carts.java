package com.glowandwick.cart;

import static org.springframework.http.HttpStatus.*;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@Transactional
public class Carts {
    private final JdbcTemplate db;

    public Carts(JdbcTemplate db) {
        this.db = db;
    }

    public long lock(String key) {
        db.update("insert into carts(owner_key) values (?) on conflict do nothing", key);
        return db.queryForObject("select id from carts where owner_key=? for update", Long.class, key);
    }

    public List<Map<String, Object>> lines(String key) {
        return db.queryForList(
                """
 select i.id as "lineId",i.inscription,v.id as "variantId",p.id as "productId",p.slug,p.name,v.name as "variantName",v.price,i.quantity,
 case when p.active and v.active then n.stock-n.reserved else 0 end stock,(select url from product_images where product_id=p.id order by position,id limit 1) image,p.category_id as "categoryId"
 from carts c join cart_items i on i.cart_id=c.id join product_variants v on v.id=i.variant_id join products p on p.id=v.product_id join inventory n on n.variant_id=v.id where c.owner_key=? order by v.id,i.id
 """,
                key);
    }

    public void set(String key, long variant, int qty, boolean add) {
        set(key, variant, qty, add, "");
    }

    public void set(String key, long variant, int quantity, boolean add, String inscription) {
        long cart = lock(key);
        String label = Objects.toString(inscription, "").strip();
        boolean custom = Boolean.TRUE.equals(db.queryForObject(
                "select exists(select 1 from customizable_products c join product_variants v using(product_id) where v.id=?)",
                Boolean.class,
                variant));
        if (label.length() > 60 || custom == label.isEmpty()) {
            throw new ResponseStatusException(
                    BAD_REQUEST, custom ? "Enter a label of up to 60 characters" : "This candle has a standard label");
        }
        int old = db.queryForObject(
                "select coalesce((select quantity from cart_items where cart_id=? and variant_id=? and inscription=?),0)",
                Integer.class,
                cart,
                variant,
                label);
        if (!add && old == 0) throw new ResponseStatusException(NOT_FOUND, "Item unavailable");
        int desired = quantity + (add ? old : 0);
        int otherUnits = db.queryForObject(
                "select coalesce(sum(quantity),0) from cart_items where cart_id=? and variant_id=? and inscription<>?",
                Integer.class,
                cart,
                variant,
                label);
        int stock = db.queryForObject(
                "select i.stock-i.reserved from inventory i join product_variants v on v.id=i.variant_id join products p on p.id=v.product_id where v.id=? and p.active and v.active",
                Integer.class,
                variant);
        if (desired < 1 || desired > 99 || desired + otherUnits > stock)
            throw new ResponseStatusException(CONFLICT, "Requested quantity exceeds availability");
        db.update(
                "insert into cart_items(cart_id,variant_id,quantity,inscription) values (?,?,?,?) on conflict(cart_id,variant_id,inscription) do update set quantity=excluded.quantity",
                cart,
                variant,
                desired,
                label);
    }

    public void updateLine(String key, long line, int quantity) {
        long cart = lock(key);
        var row = db.queryForMap("select variant_id,inscription from cart_items where cart_id=? and id=?", cart, line);
        set(key, (Long) row.get("variant_id"), quantity, false, (String) row.get("inscription"));
    }

    public void removeLine(String key, long line) {
        db.update("delete from cart_items where cart_id=? and id=?", lock(key), line);
    }

    public void remove(String key, long variant) {
        db.update("delete from cart_items where cart_id=? and variant_id=? and inscription=''", lock(key), variant);
    }

    public void merge(String guest, String customer) {
        long source = lock(guest), target = lock(customer);
        // Account items keep priority. Admit guest quantities in line order up to remaining stock.
        db.update(
                """
          with incoming as (
            select g.variant_id,g.inscription,g.quantity,g.id,
                greatest(0,inv.stock-inv.reserved-coalesce((select sum(quantity) from cart_items t where t.cart_id=? and t.variant_id=g.variant_id),0)) capacity,
                coalesce(sum(g.quantity) over(partition by g.variant_id order by g.id rows between unbounded preceding and 1 preceding),0) earlier
            from cart_items g join inventory inv using(variant_id)
            join product_variants v on v.id=g.variant_id join products p on p.id=v.product_id
            where g.cart_id=? and p.active and v.active
          )
          insert into cart_items(cart_id,variant_id,quantity,inscription)
          select ?,variant_id,least(quantity,capacity-earlier),inscription from incoming where capacity>earlier
          on conflict(cart_id,variant_id,inscription) do update set quantity=least(99,cart_items.quantity+excluded.quantity)
          """,
                target,
                source,
                target);
        db.update("delete from cart_items where cart_id=?", source);
        db.update("insert into wishlists(owner_key) values (?) on conflict do nothing", customer);
        db.update(
                "insert into wishlist_items select (select id from wishlists where owner_key=?),wi.product_id from wishlist_items wi join wishlists w on w.id=wi.wishlist_id where w.owner_key=? on conflict do nothing",
                customer,
                guest);
        db.update("delete from wishlist_items where wishlist_id=(select id from wishlists where owner_key=?)", guest);
    }
}
