package com.glowandwick.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.time.Duration;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
public class Studio {
    private static final org.slf4j.Logger log = org.slf4j.LoggerFactory.getLogger(Studio.class);
    private static final String CACHE_KEY = "store:studio";
    private final JdbcTemplate db;
    private final StringRedisTemplate cache;
    private final ObjectMapper json;

    public Studio(JdbcTemplate db, StringRedisTemplate cache, ObjectMapper json) {
        this.db = db;
        this.cache = cache;
        this.json = json;
    }

    record Settings(
            @NotBlank @Size(max = 80) String storeName,
            @NotBlank @Size(max = 60) String heroHeading,
            @NotBlank @Size(max = 60) String heroSubheading,
            @NotBlank @Pattern(regexp = "(?:/images/[a-zA-Z0-9._-]+|https://[^\\s]+)") String heroImage,
            @NotBlank @Size(max = 100) String emailSubject,
            @NotBlank @Size(max = 3000) String emailBody,
            @Email @Size(max = 254) String contactEmail,
            @Pattern(regexp = "[0-9 +().-]{0,32}") String contactPhone,
            @Size(max = 500) String businessAddress,
            @Size(max = 180) String announcement,
            @Size(max = 300) String footerCopy,
            @Pattern(regexp = "(?:https://(?:www\\.)?instagram\\.com/[a-zA-Z0-9._/]+)?") @Size(max = 500)
                    String instagramUrl,
            @Pattern(regexp = "(?:/images/[a-zA-Z0-9._-]+|https://[^\\s]+)?") @Size(max = 500) String logoUrl) {}

    private static final String PUBLIC_FIELDS =
            """
        store_name as "storeName", hero_heading as "heroHeading", hero_subheading as "heroSubheading", hero_image as "heroImage",
        contact_email as "contactEmail", contact_phone as "contactPhone", business_address as "businessAddress",
        announcement, footer_copy as "footerCopy", instagram_url as "instagramUrl", logo_url as "logoUrl"
        """;

    @GetMapping("/studio")
    Object studio() throws Exception {
        try {
            String value = cache.opsForValue().get(CACHE_KEY);
            if (value != null) return json.readTree(value);
        } catch (DataAccessException unavailable) {
            log.warn("Studio cache unavailable, reading settings from the database");
            return publicSettings();
        }
        var settings = publicSettings();
        try {
            cache.opsForValue().set(CACHE_KEY, json.writeValueAsString(settings), Duration.ofMinutes(2));
        } catch (DataAccessException unavailable) {
            log.warn("Studio cache unavailable, settings were not cached");
        }
        return settings;
    }

    private java.util.Map<String, Object> publicSettings() {
        return db.queryForMap("select " + PUBLIC_FIELDS + " from studio_settings where id=1");
    }

    @GetMapping("/admin/studio")
    Object settings() {
        return db.queryForMap("select " + PUBLIC_FIELDS
                + ",email_subject as \"emailSubject\",email_body as \"emailBody\" from studio_settings where id=1");
    }

    @PutMapping("/admin/studio")
    void update(@Valid @RequestBody Settings s) {
        db.update(
                "update studio_settings set store_name=?,hero_heading=?,hero_subheading=?,hero_image=?,email_subject=?,email_body=?,contact_email=coalesce(?,contact_email),contact_phone=coalesce(?,contact_phone),business_address=coalesce(?,business_address),announcement=coalesce(?,announcement),footer_copy=coalesce(?,footer_copy),instagram_url=coalesce(?,instagram_url),logo_url=coalesce(?,logo_url) where id=1",
                s.storeName,
                s.heroHeading,
                s.heroSubheading,
                s.heroImage,
                s.emailSubject,
                s.emailBody,
                s.contactEmail,
                s.contactPhone,
                s.businessAddress,
                s.announcement,
                s.footerCopy,
                s.instagramUrl,
                s.logoUrl);
        try {
            cache.delete(CACHE_KEY);
        } catch (DataAccessException unavailable) {
            log.warn("Studio cache unavailable, saved settings may take two minutes to appear");
        }
    }

    @GetMapping("/testimonials")
    Object testimonials() {
        return db.queryForList(
                "select u.name,r.comment,r.rating,p.name product from reviews r join users u on u.id=r.user_id join products p on p.id=r.product_id where p.active and r.moderation='PUBLISHED' order by r.id desc limit 3");
    }
}
