package com.glowandwick.auth;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Every session refresh stores a new token, so the table grows with each page load. Expired tokens are
 * already rejected; consumed ones stay until they expire because replay detection needs them.
 */
@Component
class ExpiredTokens {
    private final JdbcTemplate db;

    ExpiredTokens(JdbcTemplate db) {
        this.db = db;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 6 * 60 * 60 * 1000)
    int purge() {
        return db.update("delete from auth_tokens where expires_at<=now()");
    }
}
