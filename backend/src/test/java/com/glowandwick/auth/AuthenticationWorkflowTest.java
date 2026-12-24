package com.glowandwick.auth;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;

import com.glowandwick.security.Owner;
import com.glowandwick.security.Tokens;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@DataJpaTest(
        properties = {
            "spring.flyway.enabled=false",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "DB_PASSWORD=unit-test",
            "JWT_SECRET=test-only-signing-material-32-bytes-long"
        })
@Import({Auth.class, Tokens.class, AuthenticationWorkflowTest.Hash.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class AuthenticationWorkflowTest {
    @TestConfiguration
    static class Hash {
        @Bean
        BCryptPasswordEncoder encoder() {
            return new BCryptPasswordEncoder(4);
        }
    }

    @Autowired
    Auth auth;

    @Autowired
    JdbcTemplate db;

    @MockBean
    Owner owner;

    @MockBean
    JavaMailSender mail;

    @BeforeEach
    void createTokenTables() {
        db.execute("create table if not exists roles(id smallint primary key,name varchar(30))");
        db.execute("merge into roles key(id) values(1,'CUSTOMER')");
        db.execute(
                "create table if not exists user_roles(user_id bigint,role_id smallint,primary key(user_id,role_id))");
        db.execute(
                "create table if not exists auth_tokens(token_hash char(64) primary key,user_id bigint,purpose varchar(10),family uuid,expires_at timestamp with time zone,consumed boolean)");
    }

    @Test
    void replayRevokesDescendantsOfTheRotatedToken() {
        String email = UUID.randomUUID() + "@example.test";
        var initial = auth.register(new Auth.Register(email, "example-pass-123", "Buyer"));
        var first = new Auth.Refresh((String) initial.get("refreshToken"));
        var rotated = auth.refresh(first);
        assertNotEquals(first.refreshToken(), rotated.get("refreshToken"));
        assertThrows(ResponseStatusException.class, () -> auth.refresh(first));
        assertThrows(
                ResponseStatusException.class,
                () -> auth.refresh(new Auth.Refresh((String) rotated.get("refreshToken"))));
        assertEquals(
                email, auth.login(new Auth.Login(email, "example-pass-123")).get("email"));
    }

    @Test
    void failedResetEmailAnswersLikeAnUnknownAddress() {
        String email = UUID.randomUUID() + "@example.test";
        auth.register(new Auth.Register(email, "original-pass-123", "Buyer"));
        doThrow(new MailSendException("SMTP down")).when(mail).send(any(SimpleMailMessage.class));
        assertDoesNotThrow(() -> auth.forgot(new Auth.EmailInput(email)));
        assertDoesNotThrow(() -> auth.forgot(new Auth.EmailInput("nobody-" + email)));
    }

    @Test
    void purgeRemovesOnlyExpiredTokens() {
        String email = UUID.randomUUID() + "@example.test";
        var live = auth.register(new Auth.Register(email, "original-pass-123", "Buyer"));
        var stale = auth.login(new Auth.Login(email, "original-pass-123"));
        db.update(
                "update auth_tokens set expires_at=? where token_hash=?",
                java.sql.Timestamp.from(java.time.Instant.now().minusSeconds(60)),
                Tokens.digest((String) stale.get("refreshToken")));
        assertEquals(1, new ExpiredTokens(db).purge());
        assertDoesNotThrow(() -> auth.refresh(new Auth.Refresh((String) live.get("refreshToken"))));
    }

    @Test
    void resetLinkIsSingleUseAndRevokesOldSessions() {
        String email = UUID.randomUUID() + "@example.test";
        var account = auth.register(new Auth.Register(email, "original-pass-123", "Buyer"));
        auth.forgot(new Auth.EmailInput(email));
        var sent = ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mail).send(sent.capture());
        String message = sent.getValue().getText();
        String token = message.substring(message.indexOf("?token=") + 7);
        var reset = new Auth.Reset(token, "replacement-pass-123");
        auth.reset(reset);
        assertThrows(ResponseStatusException.class, () -> auth.reset(reset));
        assertThrows(ResponseStatusException.class, () -> auth.login(new Auth.Login(email, "original-pass-123")));
        assertThrows(
                ResponseStatusException.class,
                () -> auth.refresh(new Auth.Refresh((String) account.get("refreshToken"))));
        assertEquals(email, auth.login(new Auth.Login(email, reset.password())).get("email"));
    }
}
