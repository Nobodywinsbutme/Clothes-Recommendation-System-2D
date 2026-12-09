package com.group10.fashion.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.group10.fashion.support.IntegrationTestBase;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

// mockmvc has no servlet container, so it never does the error dispatch to /error;
// this needs a real port
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(ErrorDispatchTest.ThrowingFilterConfig.class)
class ErrorDispatchTest extends IntegrationTestBase {

    static final String BOOM = "/api/test/filter-boom";

    @LocalServerPort
    int port;

    @Test
    @DisplayName("AC-11: an exception in a servlet filter gives 500 in the common format, not 401")
    void ac11_filterExceptionReturns500CommonBody() throws Exception {
        HttpResponse<String> res = HttpClient.newHttpClient().send(
            HttpRequest.newBuilder(URI.create("http://localhost:" + port + BOOM))
                .header("Accept", "application/json")
                .GET()
                .build(),
            HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));

        assertThat(res.statusCode()).isEqualTo(500);
        JsonNode body = json.readTree(res.body());
        assertThat(body.get("status").asInt()).isEqualTo(500);
        assertThat(body.get("error").asText()).isEqualTo("Internal Server Error");
        assertThat(body.path("message").asText()).isEqualTo("Đã có lỗi xảy ra, vui lòng thử lại sau");
        assertThat(body.path("path").asText()).isEqualTo(BOOM);
        assertThat(body.has("timestamp")).isTrue();
        assertThat(res.body()).doesNotContain("secret filter detail");
        assertNoInternals(res.body());
    }

    @TestConfiguration
    static class ThrowingFilterConfig {

        // runs before spring security, like a real filter bug would
        @Bean
        FilterRegistrationBean<Filter> throwingFilter() {
            FilterRegistrationBean<Filter> reg = new FilterRegistrationBean<>((request, response, chain) -> {
                throw new IllegalStateException("secret filter detail");
            });
            reg.addUrlPatterns(BOOM);
            reg.setOrder(Ordered.HIGHEST_PRECEDENCE);
            return reg;
        }
    }
}
