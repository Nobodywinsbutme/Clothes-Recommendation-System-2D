package com.group10.fashion.studio;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.util.Map;

// Gọi ai-service POST /outfits. Mọi lỗi đổi thành một mã HTTP rõ ràng cho người dùng;
// chi tiết lỗi thật chỉ ghi vào log, không bao giờ gửi ra ngoài.
@Component
public class AiOutfitClient {

    static final String NO_MATCH = "Không tìm được outfit phù hợp. Hãy thử đổi lựa chọn của bạn.";
    static final String BUSY = "Dịch vụ gợi ý đang bận hoặc không phản hồi, vui lòng thử lại sau.";
    static final String INVALID = "Dịch vụ gợi ý trả về kết quả không hợp lệ, vui lòng thử lại sau.";

    private static final Logger log = LoggerFactory.getLogger(AiOutfitClient.class);

    private final RestClient client;
    private final ObjectMapper json;

    public AiOutfitClient(@Qualifier("aiSuggestRestClient") RestClient client, ObjectMapper json) {
        this.client = client;
        this.json = json;
    }

    /** trả về mảng JSON ai-service gửi lại; hình dạng từng món do StudioService kiểm tiếp */
    public JsonNode outfits(Map<String, Object> request) {
        String body;
        try {
            body = client.post().uri("/outfits")
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(String.class);
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 422) {
                // 422 = ai-service không tìm được món hợp với lựa chọn; người dùng đổi lựa chọn là được
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY, NO_MATCH);
            }
            log.warn("ai-service /outfits answered {}: {}", e.getStatusCode().value(), e.getResponseBodyAsString());
            throw invalid();
        } catch (RestClientException e) {
            // Không kết nối được hoặc chờ quá lâu. Hết giờ chờ lúc đang đọc kết quả thì Spring
            // không báo ResourceAccessException mà bọc lỗi I/O bên trong, nên phải xem nguyên nhân gốc.
            if (e instanceof ResourceAccessException || causedByIo(e)) {
                log.warn("ai-service /outfits unreachable or too slow: {}", e.getMessage());
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, BUSY);
            }
            log.warn("ai-service /outfits failed: {}", e.getMessage());
            throw invalid();
        }

        try {
            JsonNode answer = body == null ? null : json.readTree(body);
            if (answer == null || !answer.isArray()) {
                log.warn("ai-service /outfits did not return a JSON array: {}", body);
                throw invalid();
            }
            return answer;
        } catch (JsonProcessingException e) {
            log.warn("ai-service /outfits returned something that is not JSON: {}", body);
            throw invalid();
        }
    }

    private static boolean causedByIo(Throwable e) {
        for (Throwable t = e.getCause(); t != null; t = t.getCause()) {
            if (t instanceof IOException) {
                return true;
            }
        }
        return false;
    }

    static ResponseStatusException invalid() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, INVALID);
    }
}
