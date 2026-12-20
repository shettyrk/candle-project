package com.glowandwick.admin;

import static org.springframework.http.HttpStatus.*;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.Set;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/admin")
@Transactional
class Merchandising {
    private final JdbcTemplate db;

    Merchandising(JdbcTemplate db) {
        this.db = db;
    }

    record Term(
            @NotBlank @Pattern(regexp = "FAMILY|TAG") String kind,
            @NotBlank @Size(max = 100) String name,
            @NotNull @Size(max = 2000) Set<@Positive Long> products) {}

    @GetMapping("/terms")
    Object terms() {
        return db.queryForList(
                "select t.id,t.name,t.kind,coalesce(string_agg(l.product_id::text,',' order by l.product_id),'') products from product_terms t left join product_term_links l on l.term_id=t.id group by t.id order by kind,name");
    }

    @PostMapping("/terms")
    Object create(@Valid @RequestBody Term f) {
        long id = db.queryForObject(
                "insert into product_terms(kind,name) values(?,?) returning id", Long.class, f.kind, f.name.strip());
        members(id, f);
        return java.util.Map.of("id", id);
    }

    @PutMapping("/terms/{id}")
    void edit(@PathVariable long id, @Valid @RequestBody Term f) {
        if (db.update("update product_terms set name=? where id=? and kind=?", f.name.strip(), id, f.kind) != 1)
            throw new ResponseStatusException(CONFLICT, "Term kind is fixed at creation");
        db.update("delete from product_term_links where term_id=?", id);
        members(id, f);
    }

    private void members(long id, Term f) {
        for (long product : new java.util.TreeSet<>(f.products)) {
            db.queryForObject("select id from products where id=? for update", Long.class, product);
            if (f.kind.equals("FAMILY"))
                db.update(
                        "delete from product_term_links l using product_terms t where l.term_id=t.id and t.kind='FAMILY' and l.product_id=?",
                        product);
            db.update("insert into product_term_links values(?,?)", product, id);
        }
    }

    @DeleteMapping("/terms/{id}")
    void delete(@PathVariable long id) {
        db.update("delete from product_terms where id=?", id);
    }
}
