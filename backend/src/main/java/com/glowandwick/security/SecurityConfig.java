package com.glowandwick.security;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.web.*;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;

@org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
@Configuration
public class SecurityConfig {
    @Bean
    BCryptPasswordEncoder encoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    CorsConfigurationSource corsConfigurationSource(@Value("${STORE_URL:http://localhost:8080}") String origin) {
        var c = new CorsConfiguration();
        c.setAllowedOrigins(List.of(origin));
        c.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        c.setAllowedHeaders(
                List.of("Content-Type", "Authorization", "X-Guest-Token", "Idempotency-Key", "X-Store-Client"));
        var source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", c);
        return source;
    }

    @Bean
    SecurityFilterChain chain(HttpSecurity http, Tokens tokens, JdbcTemplate db) throws Exception {
        var jwt = new OncePerRequestFilter() {
            protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
                    throws IOException, ServletException {
                String h = req.getHeader("Authorization");
                if (h != null) {
                    try {
                        if (!h.startsWith("Bearer ")) throw new IllegalArgumentException();
                        var c = tokens.verify(h.substring(7));
                        long id = Long.parseLong(c.getSubject());
                        String sid = c.getStringClaim("sid");
                        if (sid != null
                                && !Boolean.TRUE.equals(db.queryForObject(
                                        "select exists(select 1 from auth_tokens where family=? and user_id=? and purpose='REFRESH' and not consumed and expires_at>current_timestamp)",
                                        Boolean.class,
                                        UUID.fromString(sid),
                                        id))) throw new IllegalArgumentException();
                        var roles = db.queryForList(
                                "select r.name from roles r join user_roles ur on ur.role_id=r.id join users u on u.id=ur.user_id where u.active and u.id=? and u.security_version=?",
                                String.class,
                                id,
                                c.getIntegerClaim("v"));
                        if (roles.isEmpty()) throw new IllegalArgumentException();
                        SecurityContextHolder.getContext()
                                .setAuthentication(new UsernamePasswordAuthenticationToken(
                                        id,
                                        null,
                                        roles.stream()
                                                .map(r -> new SimpleGrantedAuthority("ROLE_" + r))
                                                .toList()));
                    } catch (org.springframework.dao.DataAccessException unavailable) {
                        res.sendError(503);
                        return;
                    } catch (Exception e) {
                        res.sendError(401);
                        return;
                    }
                }
                chain.doFilter(req, res);
            }
        };
        return http.csrf(c -> c.disable())
                .cors(c -> {})
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.requestMatchers("/api/v1/admin/**")
                        .hasRole("ADMIN")
                        .requestMatchers(
                                "/api/v1/account/**",
                                "/api/v1/account",
                                "/api/v1/auth/me",
                                "/api/v1/auth/change-password",
                                "/api/v1/auth/sessions",
                                "/api/v1/auth/sessions/**")
                        .authenticated()
                        .anyRequest()
                        .permitAll())
                .exceptionHandling(e -> e.authenticationEntryPoint((q, r, x) -> r.sendError(401)))
                .addFilterBefore(jwt, UsernamePasswordAuthenticationFilter.class)
                .build();
    }
}
