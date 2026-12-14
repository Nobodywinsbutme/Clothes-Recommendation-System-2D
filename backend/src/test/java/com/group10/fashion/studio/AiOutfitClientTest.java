package com.group10.fashion.studio;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** Unit test mapping lỗi của client AI; không gọi HTTP thật. */
@Tag("unit")
class AiOutfitClientTest {

    private MockRestServiceServer server;
    private AiOutfitClient ai;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        RestClient client = builder.baseUrl("http://ai.test").build();
        ai = new AiOutfitClient(client, new ObjectMapper());
    }

    @Test
    @DisplayName("trả về array JSON mà AI gửi")
    void returnsJsonArrayFromAi() {
        server.expect(requestTo("http://ai.test/outfits"))
            .andExpect(method(HttpMethod.POST))
            .andExpect(content().json("{\"answers\":{}}"))
            .andRespond(withSuccess("""
                [{"id":"13","slot":"top"},{"id":"139798","slot":"bottom"}]
                """, MediaType.APPLICATION_JSON));

        JsonNode answer = ai.outfits(Map.of("answers", Map.of()));

        assertThat(answer.isArray()).isTrue();
        assertThat(answer.size()).isEqualTo(2);
        assertThat(answer.get(0).get("id").asText()).isEqualTo("13");
        server.verify();
    }

    @Test
    @DisplayName("AI trả 422 thành 422 kèm thông điệp tiếng Việt")
    void maps422ToNoMatch() {
        server.expect(requestTo("http://ai.test/outfits"))
            .andRespond(withStatus(HttpStatus.UNPROCESSABLE_ENTITY)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"detail\":\"No matching top with an available photo.\"}"));

        assertThatThrownBy(() -> ai.outfits(Map.of()))
            .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                assertThat(error.getStatusCode().value()).isEqualTo(422);
                assertThat(error.getReason()).isEqualTo(AiOutfitClient.NO_MATCH);
            });
        server.verify();
    }

    @Test
    @DisplayName("AI trả 5xx thành 502, không lộ nội dung lỗi")
    void maps5xxTo502WithoutLeakingDetails() {
        server.expect(requestTo("http://ai.test/outfits"))
            .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"detail\":\"Traceback: qdrant at 10.0.0.5:6333\"}"));

        assertThatThrownBy(() -> ai.outfits(Map.of()))
            .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                assertThat(error.getStatusCode().value()).isEqualTo(502);
                assertThat(error.getReason()).isEqualTo(AiOutfitClient.INVALID);
                assertThat(error.getReason()).doesNotContain("Traceback").doesNotContain("qdrant");
            });
        server.verify();
    }

    @Test
    @DisplayName("AI trả nội dung không phải JSON thành 502")
    void nonJsonBodyGives502() {
        server.expect(requestTo("http://ai.test/outfits"))
            .andRespond(withSuccess("this is not json", MediaType.TEXT_PLAIN));

        assertThatThrownBy(() -> ai.outfits(Map.of()))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode().value()).isEqualTo(502));
        server.verify();
    }

    @Test
    @DisplayName("AI trả JSON không phải array thành 502")
    void nonArrayJsonGives502() {
        server.expect(requestTo("http://ai.test/outfits"))
            .andRespond(withSuccess("{\"detail\":\"unexpected\"}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> ai.outfits(Map.of()))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode().value()).isEqualTo(502));
        server.verify();
    }

    @Test
    @DisplayName("lỗi kết nối/I-O chuyển thành 503")
    void mapsIoFailureTo503() {
        server.expect(requestTo("http://ai.test/outfits"))
            .andRespond(withException(new IOException("connection reset")));

        assertThatThrownBy(() -> ai.outfits(Map.of()))
            .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                assertThat(error.getStatusCode().value()).isEqualTo(503);
                assertThat(error.getReason()).isEqualTo(AiOutfitClient.BUSY);
            });
        server.verify();
    }
}
