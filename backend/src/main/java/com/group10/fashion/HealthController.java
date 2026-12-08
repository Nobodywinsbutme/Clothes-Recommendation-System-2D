package com.group10.fashion;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.Map;

@RestController
public class HealthController {

    public record PingAiResponse(String backend, String aiService) {}

    private static final Logger log = LoggerFactory.getLogger(HealthController.class);

    private final RestClient aiRestClient;

    public HealthController(RestClient aiRestClient) {
        this.aiRestClient = aiRestClient;
    }

    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of("service", "backend", "status", "ok");
    }

    @GetMapping("/api/ping-ai")
    public ResponseEntity<PingAiResponse> pingAi() {
        try {
            // retrieve() throws on any non-2xx, so reaching the next line means the ai is up
            aiRestClient.get().uri("/health").retrieve().toBodilessEntity();
            return ResponseEntity.ok(new PingAiResponse("ok", "ok"));
        } catch (RestClientException e) {
            // the reason stays in the log; the response must not expose hosts or ports
            log.warn("ai-service health check failed: {}", e.getMessage());
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(new PingAiResponse("ok", "down"));
        }
    }
}
