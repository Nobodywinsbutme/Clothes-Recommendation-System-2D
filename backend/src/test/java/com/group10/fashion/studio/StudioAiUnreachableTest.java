package com.group10.fashion.studio;

import com.group10.fashion.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.net.ServerSocket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class StudioAiUnreachableTest extends IntegrationTestBase {

    static final int CLOSED_PORT = closedPort();

    @DynamicPropertySource
    static void aiService(DynamicPropertyRegistry registry) {
        registry.add("app.ai-service.url", () -> "http://localhost:" + CLOSED_PORT);
    }

    // mượn một cổng trống rồi trả lại ngay, nên không có gì nghe ở cổng đó
    private static int closedPort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("AC-5: unreachable ai service gives 503 and stores nothing")
    void ac5_aiUnreachableReturns503() throws Exception {
        String email = uniqueEmail();
        MvcResult reg = register(email, "password123", "Lan");
        String token = readJson(reg).get("token").asText();

        MvcResult res = mvc.perform(post("/api/studio/suggest")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"answers\":{\"layout\":[\"Dress\"]}}"))
            .andReturn();

        assertThat(res.getResponse().getStatus()).isEqualTo(503);
        assertThat(readJson(res).get("status").asInt()).isEqualTo(503);
        assertThat(body(res)).doesNotContain(String.valueOf(CLOSED_PORT));
        assertNoInternals(body(res));
        Integer stored = jdbc.queryForObject(
            "select count(*) from looks l join users u on u.id = l.owner_id where u.email = ?",
            Integer.class, email);
        assertThat(stored).isZero();
    }
}
