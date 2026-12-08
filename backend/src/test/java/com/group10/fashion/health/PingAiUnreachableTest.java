package com.group10.fashion.health;

import com.group10.fashion.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.net.ServerSocket;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class PingAiUnreachableTest extends IntegrationTestBase {

    static final int CLOSED_PORT = closedPort();

    @DynamicPropertySource
    static void aiService(DynamicPropertyRegistry registry) {
        registry.add("app.ai-service.url", () -> "http://localhost:" + CLOSED_PORT);
        registry.add("app.ai-service.timeout", () -> "1s");
    }

    // grab a free port and release it, so nothing listens there
    private static int closedPort() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("AC-15: unreachable ai service gives 503 with exactly backend ok and aiService down")
    void ac15_aiUnreachableReturns503() throws Exception {
        MvcResult res = mvc.perform(get("/api/ping-ai")).andReturn();

        PingAiTest.assertDown(res);
    }
}
