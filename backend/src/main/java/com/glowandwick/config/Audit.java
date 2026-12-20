package com.glowandwick.config;

import com.glowandwick.security.Owner;
import jakarta.servlet.http.*;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.*;

@Configuration
public class Audit implements WebMvcConfigurer {
    private final Owner owner;
    private final JdbcTemplate db;

    public Audit(Owner owner, JdbcTemplate db) {
        this.owner = owner;
        this.db = db;
    }

    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
                    public void afterCompletion(HttpServletRequest q, HttpServletResponse r, Object h, Exception e) {
                        if (!q.getMethod().equals("GET") && r.getStatus() < 400)
                            db.update(
                                    "insert into audit_logs(actor_id,action,resource) values (?,?,?)",
                                    owner.userId(),
                                    q.getMethod(),
                                    q.getRequestURI());
                    }
                })
                .addPathPatterns("/api/v1/admin/**");
    }
}
