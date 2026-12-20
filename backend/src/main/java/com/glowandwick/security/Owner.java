package com.glowandwick.security;

import static org.springframework.http.HttpStatus.*;

import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
public class Owner {
    private final HttpServletRequest request;

    public Owner(HttpServletRequest request) {
        this.request = request;
    }

    public Long userId() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof Long id ? id : null;
    }

    public long required() {
        Long id = userId();
        if (id == null) throw new ResponseStatusException(UNAUTHORIZED, "Sign in to continue");
        return id;
    }

    public String key() {
        return userId() == null ? guest() : "u:" + userId();
    }

    public String guest() {
        try {
            return "g:" + UUID.fromString(request.getHeader("X-Guest-Token"));
        } catch (RuntimeException e) {
            throw new ResponseStatusException(BAD_REQUEST, "A guest session identifier is required");
        }
    }
}
