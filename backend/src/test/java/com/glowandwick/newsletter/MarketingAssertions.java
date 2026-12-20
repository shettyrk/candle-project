package com.glowandwick.newsletter;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.glowandwick.security.Owner;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

public final class MarketingAssertions {
    private MarketingAssertions() {}

    public static void verify(JdbcTemplate db) {
        var sender = mock(JavaMailSender.class);
        var owner = mock(Owner.class);
        var marketing = new Marketing(db, sender, owner);
        marketing.origin = "https://store.example.test";
        marketing.sender = "studio@example.test";
        String email = UUID.randomUUID() + "@example.test";
        long user = db.queryForObject(
                "insert into users(name,email,password_hash) values('Buyer',?,'fixture') returning id",
                Long.class,
                email);
        when(owner.required()).thenReturn(user);
        marketing.preferences(new Marketing.Preferences(true, true));
        marketing.create(new Marketing.Campaign(
                "Collection launch",
                "Studio news",
                "Fresh scents",
                OffsetDateTime.now().minusMinutes(1),
                true));
        marketing.queue();
        marketing.deliver();
        verifyNoInteractions(sender);
        marketing.enabled = true;
        marketing.deliver();
        org.mockito.Mockito.verify(sender, times(1)).send(any(SimpleMailMessage.class));
        assertEquals(
                0, db.queryForObject("select count(*) from marketing_deliveries where kind='CAMPAIGN'", Integer.class));
        var token = db.queryForObject("select token from newsletter_subscribers where email=?", UUID.class, email);
        marketing.confirm(new Marketing.Token(token));
        long cart = db.queryForObject("insert into carts(owner_key) values(?) returning id", Long.class, "u:" + user);
        db.update("insert into cart_items(cart_id,variant_id,quantity) values(?,1,1)", cart);
        db.update("update carts set touched_at=now()-interval '25 hours' where id=?", cart);
        marketing.queue();
        marketing.queue();
        marketing.deliver();
        marketing.deliver();
        org.mockito.Mockito.verify(sender, times(3)).send(any(SimpleMailMessage.class));
        marketing.unsubscribe(new Marketing.Token(token));
        assertEquals(
                0,
                db.queryForObject("select count(*) from newsletter_subscribers where email=?", Integer.class, email));
    }
}
