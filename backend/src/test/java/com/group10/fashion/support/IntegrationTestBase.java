package com.group10.fashion.support;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.containers.MySQLContainer;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
public abstract class IntegrationTestBase {

    // one container for the whole test run; started once, removed by testcontainers when the jvm exits
    protected static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.4");

    static {
        MYSQL.start();
    }

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
    }

    @Autowired
    protected MockMvc mvc;

    @Autowired
    protected ObjectMapper json;

    protected String uniqueEmail() {
        return "user-" + UUID.randomUUID() + "@example.com";
    }

    protected MvcResult register(String email, String password, String displayName) throws Exception {
        String body = json.writeValueAsString(Map.of(
            "email", email, "password", password, "displayName", displayName));
        return mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(body))
            .andReturn();
    }

    /** registers a fresh user and returns its bearer token */
    protected String newUserToken() throws Exception {
        MvcResult result = register(uniqueEmail(), "password123", "Test User");
        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        return readJson(result).get("token").asText();
    }

    protected JsonNode readJson(MvcResult result) throws Exception {
        return json.readTree(body(result));
    }

    protected String body(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    // error bodies must never show internals (NFR-2)
    protected void assertNoInternals(String body) {
        assertThat(body)
            .doesNotContain("Exception")
            .doesNotContain("org.")
            .doesNotContain("java.")
            .doesNotContain("at com.")
            .doesNotContain("SQL");
    }
}
