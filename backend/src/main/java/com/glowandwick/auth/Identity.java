package com.glowandwick.auth;

import jakarta.persistence.*;

@Entity
@Table(name = "users")
public class Identity {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    Long id;

    String name, email;

    @Column(name = "password_hash")
    String passwordHash;

    boolean active = true;
    int securityVersion;

    protected Identity() {}

    Identity(String name, String email, String hash) {
        this.name = name;
        this.email = email;
        passwordHash = hash;
    }
}
