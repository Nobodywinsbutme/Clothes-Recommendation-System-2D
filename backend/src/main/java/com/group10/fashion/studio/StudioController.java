package com.group10.fashion.studio;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/studio")
public class StudioController {

    /**
     * Câu trả lời của người dùng: mỗi câu hỏi là một danh sách lựa chọn.
     * Có giới hạn vì toàn bộ được lưu vào DB và gửi cho ai-service.
     */
    public record SuggestRequest(
        @NotNull(message = "Không được để trống")
        @Size(max = 25, message = "Tối đa 25 câu trả lời")
        Map<@NotBlank(message = "Không được để trống") @Size(max = 50, message = "Tối đa 50 ký tự") String,
            @NotNull(message = "Không được để trống") @Size(max = 20, message = "Tối đa 20 lựa chọn")
            List<@NotNull(message = "Không được để trống") @Size(max = 100, message = "Tối đa 100 ký tự") String>> answers,

        UUID previousId,

        @Size(max = 25, message = "Tối đa 25 câu trả lời")
        Map<@NotBlank(message = "Không được để trống") @Size(max = 50, message = "Tối đa 50 ký tự") String,
            @NotNull(message = "Không được để trống") @Size(max = 20, message = "Tối đa 20 lựa chọn")
            List<@NotNull(message = "Không được để trống") @Size(max = 100, message = "Tối đa 100 ký tự") String>> feedback) {

        // feedback là lời chê một outfit cụ thể, nên phải đi kèm outfit đó
        @AssertTrue(message = "Chỉ gửi feedback khi sửa một outfit trước đó")
        public boolean isFeedbackWithPrevious() {
            return feedback == null || previousId != null;
        }
    }

    public record SaveRequest(
        @NotBlank(message = "Không được để trống") @Size(max = 80, message = "Tối đa 80 ký tự") String title,
        @Size(max = 300, message = "Tối đa 300 ký tự") String description) {

        // bỏ khoảng trắng hai đầu trước khi kiểm độ dài, để "  Đi biển  " được tính là 7 ký tự
        public SaveRequest {
            title = title == null ? null : title.strip();
            description = description == null ? null : description.strip();
        }
    }

    public record LookItemResponse(String id, String slot, String category, String color, String image,
                                   List<String> attributes) {}

    public record LookResponse(String id, String title, String description, String author,
                               List<LookItemResponse> items, Instant createdAt,
                               boolean mine, boolean saved, boolean shared, int likes) {}

    /** liked: id look và look mẫu người xem đang tim; sampleCounts: chỉ các look mẫu có ít nhất một tim */
    public record BoardResponse(List<LookResponse> looks, List<String> liked, Map<String, Integer> sampleCounts) {}

    // Boolean (không phải boolean) để thiếu "liked" hoặc "liked": null thành lỗi 400, không ngầm hiểu là false
    public record LoveRequest(@NotNull(message = "Không được để trống") Boolean liked) {}

    private final StudioService studio;

    public StudioController(StudioService studio) {
        this.studio = studio;
    }

    @GetMapping
    public BoardResponse board(Authentication auth) {
        boolean signedIn = auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken);
        return studio.board(signedIn ? auth.getName() : null);
    }

    @PostMapping("/suggest")
    public LookResponse suggest(Authentication auth, @Valid @RequestBody SuggestRequest request) {
        return studio.suggest(auth.getName(), request);
    }

    @PutMapping("/{id}/save")
    public Map<String, Boolean> save(Authentication auth, @PathVariable String id,
                                     @Valid @RequestBody SaveRequest request) {
        studio.save(auth.getName(), id, request);
        return Map.of("saved", true);
    }

    @PutMapping("/{id}/share")
    public Map<String, Boolean> share(Authentication auth, @PathVariable String id) {
        studio.share(auth.getName(), id);
        return Map.of("shared", true);
    }

    @PutMapping("/{id}/love")
    public Map<String, Boolean> love(Authentication auth, @PathVariable String id,
                                     @Valid @RequestBody LoveRequest request) {
        studio.love(auth.getName(), id, request.liked());
        return Map.of("liked", request.liked());
    }

    @PutMapping("/{id}/impression")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void impression(Authentication auth, @PathVariable String id) {
        studio.impression(auth.getName(), id);
    }

    // Frontend cũ gọi endpoint này trước khi tải board. Không nhập gì cả, chỉ trả lời thật
    // là "không nhập", để board không bị lỗi cho tới khi frontend bỏ lời gọi này.
    @PostMapping("/import")
    public Map<String, Boolean> importLooks(@RequestBody(required = false) String ignored) {
        return Map.of("imported", false);
    }
}
