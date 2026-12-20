package com.glowandwick.auth;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** Browser sessions use a host-only cookie. Non-browser bearer clients retain the original JSON contract. */
@RestController
@RequestMapping("/api/v1/auth")
class SessionApi {
    private static final String COOKIE = "gw_refresh";
    private final Auth auth;
    private final boolean secure;

    SessionApi(Auth auth, @Value("${STORE_URL:http://localhost:8080}") String origin) {
        this.auth = auth;
        this.secure = origin.startsWith("https://");
    }

    private void cookie(HttpServletResponse response, String value, Duration ttl) {
        response.addHeader(
                HttpHeaders.SET_COOKIE,
                ResponseCookie.from(COOKIE, value)
                        .httpOnly(true)
                        .secure(secure)
                        .sameSite("Strict")
                        .path("/api/v1/auth")
                        .maxAge(ttl)
                        .build()
                        .toString());
    }

    private Map<String, Object> deliver(Map<String, Object> session, String client, HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        if (!"browser".equals(client)) return session;
        var body = new LinkedHashMap<>(session);
        cookie(response, (String) body.remove("refreshToken"), Duration.ofDays(30));
        return body;
    }

    private Auth.Refresh credential(String client, String cookie, Auth.Refresh nativeToken) {
        if (cookie != null) {
            if (!"browser".equals(client))
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Browser session header required");
            return new Auth.Refresh(cookie);
        }
        if (nativeToken != null) return nativeToken;
        throw Auth.invalid();
    }

    @PostMapping("/register")
    Map<String, Object> register(
            @Valid @RequestBody Auth.Register body,
            @RequestHeader(value = "X-Store-Client", required = false) String client,
            HttpServletResponse response) {
        return deliver(auth.register(body), client, response);
    }

    @PostMapping("/login")
    Map<String, Object> login(
            @Valid @RequestBody Auth.Login body,
            @RequestHeader(value = "X-Store-Client", required = false) String client,
            HttpServletResponse response) {
        return deliver(auth.login(body), client, response);
    }

    @PostMapping("/refresh")
    Map<String, Object> refresh(
            @Valid @RequestBody(required = false) Auth.Refresh body,
            @CookieValue(value = COOKIE, required = false) String cookie,
            @RequestHeader(value = "X-Store-Client", required = false) String client,
            HttpServletResponse response) {
        return deliver(auth.refresh(credential(client, cookie, body)), client, response);
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout(
            @Valid @RequestBody(required = false) Auth.Refresh body,
            @CookieValue(value = COOKIE, required = false) String cookie,
            @RequestHeader(value = "X-Store-Client", required = false) String client,
            HttpServletResponse response) {
        if (cookie != null || body != null) auth.logout(credential(client, cookie, body));
        cookie(response, "", Duration.ZERO);
    }
}
