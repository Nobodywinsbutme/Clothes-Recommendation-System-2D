package com.group10.fashion.health;

import com.fasterxml.jackson.databind.JsonNode;
import com.group10.fashion.support.IntegrationTestBase;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class PingAiTest extends IntegrationTestBase {

    enum Mode { OK, ERROR, SLOW }

    static volatile Mode mode = Mode.OK;
    static final HttpServer AI_STUB = startStub();

    // a fake ai-service: real http on a random port, behavior switched per test
    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/health", exchange -> {
                try {
                    switch (mode) {
                        case OK -> reply(exchange, 200, "{\"service\":\"ai-service\",\"status\":\"ok\"}");
                        case ERROR -> reply(exchange, 500, "{\"detail\":\"boom\"}");
                        case SLOW -> {
                            Thread.sleep(3000);
                            reply(exchange, 200, "{\"service\":\"ai-service\",\"status\":\"ok\"}");
                        }
                    }
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                } catch (IOException ignored) {
                    // the backend gave up waiting and closed the connection, which is the point of the slow mode
                }
            });
            server.setExecutor(Executors.newCachedThreadPool());
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void reply(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @DynamicPropertySource
    static void aiService(DynamicPropertyRegistry registry) {
        registry.add("app.ai-service.url", () -> "http://localhost:" + AI_STUB.getAddress().getPort());
        registry.add("app.ai-service.timeout", () -> "1s");
    }

    @AfterAll
    static void stopStub() {
        AI_STUB.stop(0);
    }

    @Test
    @DisplayName("AC-14: ai health ok gives 200 with backend ok and aiService ok")
    void ac14_aiUpReturns200() throws Exception {
        mode = Mode.OK;

        MvcResult res = mvc.perform(get("/api/ping-ai")).andReturn();

        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        JsonNode body = readJson(res);
        assertThat(body.get("backend").asText()).isEqualTo("ok");
        assertThat(body.get("aiService").asText()).isEqualTo("ok");
        assertThat(body.size()).isEqualTo(2);
    }

    @Test
    @DisplayName("AC-16: ai health slower than the timeout gives 503 within timeout + 1s")
    void ac16_aiTimeoutReturns503Quickly() throws Exception {
        mode = Mode.SLOW;

        long start = System.nanoTime();
        MvcResult res = mvc.perform(get("/api/ping-ai")).andReturn();
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;

        assertDown(res);
        assertThat(elapsedMs).as("elapsed ms").isLessThan(2000);
    }

    @Test
    @DisplayName("AC-17: ai health answering 500 gives 503")
    void ac17_aiErrorReturns503() throws Exception {
        mode = Mode.ERROR;

        MvcResult res = mvc.perform(get("/api/ping-ai")).andReturn();

        assertDown(res);
    }

    static void assertDown(MvcResult res) throws Exception {
        assertThat(res.getResponse().getStatus()).isEqualTo(503);
        String body = res.getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertThat(body).isEqualToIgnoringWhitespace("{\"backend\":\"ok\",\"aiService\":\"down\"}");
    }
}
