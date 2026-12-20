package com.glowandwick;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.glowandwick.notification.OrderMail;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(
        properties = {
            "spring.datasource.url=jdbc:h2:mem:http;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
            "spring.datasource.username=sa",
            "spring.datasource.password=",
            "spring.flyway.enabled=false",
            "spring.jpa.hibernate.ddl-auto=create-drop",
            "JWT_SECRET=unit-test-only-32-byte-signing-secret",
            "spring.task.scheduling.enabled=false"
        })
@AutoConfigureMockMvc
class ApplicationHttpTest {
    @Autowired
    MockMvc http;

    @Autowired
    JdbcTemplate db;

    @Autowired
    ObjectMapper json;

    @MockBean
    StringRedisTemplate redis;

    @MockBean
    OrderMail orderMail;

    @Test
    void openApiDocumentsCriticalOperations() throws Exception {
        http.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/checkout'].post").exists())
                .andExpect(jsonPath("$.paths['/api/v1/payments/webhook'].post").exists());
    }

    @org.junit.jupiter.api.BeforeEach
    void schema() {
        db.execute("create table if not exists roles(id smallint primary key,name varchar(30))");
        db.execute("merge into roles key(id) values(1,'CUSTOMER')");
        db.execute(
                "create table if not exists user_roles(user_id bigint,role_id smallint,primary key(user_id,role_id))");
        db.execute(
                "create table if not exists auth_tokens(token_hash char(64) primary key,user_id bigint,purpose varchar(10),family uuid,expires_at timestamp with time zone,consumed boolean)");
        db.execute("alter table users add if not exists created_at timestamp default current_timestamp");
    }

    @Test
    void registeredCustomerCanReadOwnAccountAndCannotReadAdminDashboard() throws Exception {
        String email = UUID.randomUUID() + "@example.test";
        byte[] request =
                json.writeValueAsBytes(Map.of("name", "Studio buyer", "email", email, "password", "unit-password-123"));
        var response = http.perform(post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content(request))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        String bearer = "Bearer "
                + json.readTree(response.getContentAsString())
                        .get("accessToken")
                        .asText();
        http.perform(get("/api/v1/account").header("Authorization", bearer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email));
        http.perform(get("/api/v1/admin/dashboard").header("Authorization", bearer))
                .andExpect(status().isForbidden());
        http.perform(get("/api/v1/account")).andExpect(status().isUnauthorized());
    }

    @Test
    void browserAdminRoleRotationAndRevocation() throws Exception {
        String email = UUID.randomUUID() + "@example.test", password = "test-password-123";
        var body = json.writeValueAsBytes(Map.of("name", "Administrator", "email", email, "password", password));
        http.perform(post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isOk());
        db.execute("merge into roles key(id) values(2,'ADMIN')");
        db.update("insert into user_roles select id,2 from users where email=?", email);
        var login = http.perform(post("/api/v1/auth/login")
                        .header("X-Store-Client", "browser")
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"))
                .andExpect(jsonPath("$.refreshToken").doesNotExist())
                .andReturn()
                .getResponse();
        var cookie = login.getCookie("gw_refresh");
        org.junit.jupiter.api.Assertions.assertTrue(cookie.isHttpOnly());
        String token = "Bearer "
                + json.readTree(login.getContentAsString()).get("accessToken").asText();
        http.perform(get("/api/v1/auth/me").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountStatus").value("ACTIVE"));
        http.perform(post("/api/v1/auth/refresh").cookie(cookie)).andExpect(status().isForbidden());
        var rotated = http.perform(post("/api/v1/auth/refresh").cookie(cookie).header("X-Store-Client", "browser"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getCookie("gw_refresh");
        org.junit.jupiter.api.Assertions.assertNotEquals(cookie.getValue(), rotated.getValue());
        http.perform(post("/api/v1/auth/logout").cookie(rotated).header("X-Store-Client", "browser"))
                .andExpect(status().isNoContent());
        http.perform(get("/api/v1/auth/me").header("Authorization", token)).andExpect(status().isUnauthorized());
        http.perform(get("/api/v1/admin/products")).andExpect(status().isUnauthorized());
    }

    @Test
    void adminCanCreateAnotherAdminButCustomerCannot() throws Exception {
        db.execute("merge into roles key(id) values(2,'ADMIN')");
        db.execute(
                "create table if not exists audit_logs(id bigint generated by default as identity primary key,actor_id bigint,action varchar(10),resource varchar(500),created_at timestamp default current_timestamp)");
        String adminEmail = UUID.randomUUID() + "@example.test", password = "test-password-123";
        register(adminEmail, password);
        db.update("insert into user_roles select id,2 from users where email=?", adminEmail);
        String admin = login(adminEmail, password);

        String newEmail = UUID.randomUUID() + "@example.test", newPassword = "second-admin-pass-1";
        byte[] request =
                json.writeValueAsBytes(Map.of("name", "Second admin", "email", newEmail, "password", newPassword));
        String customerToken = register(UUID.randomUUID() + "@example.test", password);
        http.perform(post("/api/v1/admin/team")
                        .header("Authorization", customerToken)
                        .contentType("application/json")
                        .content(request))
                .andExpect(status().isForbidden());
        http.perform(post("/api/v1/admin/team")
                        .header("Authorization", admin)
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(
                                Map.of("name", "Short", "email", newEmail, "password", "too-short"))))
                .andExpect(status().isBadRequest());
        http.perform(post("/api/v1/admin/team")
                        .header("Authorization", admin)
                        .contentType("application/json")
                        .content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(newEmail));
        http.perform(post("/api/v1/admin/team")
                        .header("Authorization", admin)
                        .contentType("application/json")
                        .content(request))
                .andExpect(status().isConflict());
        http.perform(post("/api/v1/auth/login")
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("email", newEmail, "password", newPassword))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("ADMIN"));
        http.perform(get("/api/v1/admin/team").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.email=='" + newEmail + "')]").exists());
    }

    private String register(String email, String password) throws Exception {
        var body = json.writeValueAsBytes(Map.of("name", "Studio member", "email", email, "password", password));
        var response = http.perform(post("/api/v1/auth/register")
                        .contentType("application/json")
                        .content(body))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        return "Bearer "
                + json.readTree(response.getContentAsString())
                        .get("accessToken")
                        .asText();
    }

    private String login(String email, String password) throws Exception {
        var response = http.perform(post("/api/v1/auth/login")
                        .contentType("application/json")
                        .content(json.writeValueAsBytes(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        return "Bearer "
                + json.readTree(response.getContentAsString())
                        .get("accessToken")
                        .asText();
    }
}
