package com.glowandwick.auth;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface Identities extends JpaRepository<Identity, Long> {
    Optional<Identity> findByEmail(String email);
}
