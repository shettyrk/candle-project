package com.glowandwick.auth;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.stereotype.Component;

@Component
class AdminBootstrap implements ApplicationRunner {
    private final Auth auth;
    private final Identities users;

    @Value("${ADMIN_EMAIL:}")
    String email;

    @Value("${ADMIN_PASSWORD:}")
    String password;

    AdminBootstrap(Auth auth, Identities users) {
        this.auth = auth;
        this.users = users;
    }

    public void run(ApplicationArguments args) {
        if (!email.isBlank() && users.findByEmail(Auth.normalize(email)).isEmpty()) {
            if (password.length() < 14) throw new IllegalStateException("Bootstrap password requires 14 characters");
            auth.create("Store administrator", email, password, "ADMIN");
        }
    }
}
