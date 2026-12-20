package com.glowandwick.config;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.List;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
class Traffic extends OncePerRequestFilter {
    private final StringRedisTemplate redis;

    Traffic(StringRedisTemplate redis) {
        this.redis = redis;
    }

    private static final DefaultRedisScript<Long> COUNTER = new DefaultRedisScript<>(
            "local n=redis.call('INCR',KEYS[1]); if n==1 then redis.call('EXPIRE',KEYS[1],60) end; return n",
            Long.class);
    /**
     * Requests per minute per client address. Refresh runs on every page load for a
     * signed-in shopper (the access token lives only in memory), and many shoppers
     * can share one public address behind carrier NAT, so it gets a larger budget.
     * Its HttpOnly, rotating, replay-checked cookie is not guessable, so the low
     * brute-force limit adds nothing there.
     */
    static int limit(String path) {
        return path.equals("/api/v1/auth/refresh") ? 300 : 25;
    }

    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws IOException, ServletException {
        String p = req.getRequestURI();
        if (req.getMethod().equals("POST")
                && (p.startsWith("/api/v1/auth/")
                        || p.equals("/api/v1/contact")
                        || p.equals("/api/v1/newsletter")
                        || p.equals("/api/v1/checkout")
                        || p.equals("/api/v1/orders"))) {
            try {
                Long n = redis.execute(COUNTER, List.of("store:limit:" + p + ":" + req.getRemoteAddr()));
                if (n != null && n > limit(p)) {
                    res.setHeader("Retry-After", "60");
                    res.sendError(429);
                    return;
                }
            } catch (org.springframework.dao.DataAccessException e) {
                res.sendError(503, "Session service unavailable");
                return;
            }
        }
        chain.doFilter(req, res);
    }
}
