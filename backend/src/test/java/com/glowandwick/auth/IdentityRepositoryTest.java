package com.glowandwick.auth;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;

@DataJpaTest(
        properties = {
            "spring.flyway.enabled=false",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "DB_PASSWORD=unit-test"
        })
class IdentityRepositoryTest {
    @Autowired
    Identities identities;

    @Autowired
    TestEntityManager entities;

    @Test
    void registrationPersistsAndLooksUpIdentityByNormalizedEmail() {
        String email = Auth.normalize("  Studio@EXAMPLE.TEST  ");
        Identity account = identities.saveAndFlush(new Identity("Studio", email, "test-hash"));
        entities.clear();
        Identity reloaded = identities.findByEmail("studio@example.test").orElseThrow();
        assertEquals(account.id, reloaded.id);
        assertTrue(reloaded.active);
        assertEquals("test-hash", reloaded.passwordHash);
    }
}
