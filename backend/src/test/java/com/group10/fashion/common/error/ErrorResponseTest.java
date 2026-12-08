package com.group10.fashion.common.error;

import com.fasterxml.jackson.databind.JsonNode;
import com.group10.fashion.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@Import(ErrorResponseTest.BoomController.class)
class ErrorResponseTest extends IntegrationTestBase {

    static final String MSG_400 = "Dữ liệu không hợp lệ";
    static final String MSG_401 = "Bạn chưa đăng nhập hoặc phiên đăng nhập đã hết hạn";
    static final String MSG_404 = "Không tìm thấy";
    static final String MSG_500 = "Đã có lỗi xảy ra, vui lòng thử lại sau";
    static final String MSG_OTHER_4XX = "Yêu cầu không hợp lệ";

    // only exists in this test context, so no production endpoint has to crash on purpose
    @RestController
    static class BoomController {
        @GetMapping("/api/test/boom")
        String boom() {
            throw new IllegalStateException("secret internal detail");
        }
    }

    @Test
    @DisplayName("AC-7: no token on a protected endpoint gives 401 with the common error body")
    void ac7_noTokenReturns401Body() throws Exception {
        MvcResult res = mvc.perform(get("/api/history")).andReturn();

        assertErrorBody(res, 401, "Unauthorized", MSG_401, "/api/history");
    }

    @Test
    @DisplayName("AC-8: duplicate email gives 409 with the existing message")
    void ac8_duplicateEmailReturns409Body() throws Exception {
        String email = uniqueEmail();
        assertThat(register(email, "password123", "First").getResponse().getStatus()).isEqualTo(201);

        MvcResult res = register(email, "password123", "Second");

        assertErrorBody(res, 409, "Conflict", "Email đã được sử dụng", "/api/auth/register");
    }

    @Test
    @DisplayName("AC-9: wrong password gives 401 with the existing message")
    void ac9_wrongPasswordReturns401Body() throws Exception {
        String email = uniqueEmail();
        register(email, "password123", "User");

        MvcResult res = mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", "wrong-password"))))
            .andReturn();

        assertErrorBody(res, 401, "Unauthorized", "Email hoặc mật khẩu không đúng", "/api/auth/login");
    }

    @Test
    @DisplayName("AC-10: unknown path with a valid token gives 404 with the common error body")
    void ac10_unknownPathReturns404Body() throws Exception {
        String token = newUserToken();

        MvcResult res = mvc.perform(get("/api/does-not-exist").header("Authorization", "Bearer " + token)).andReturn();

        assertErrorBody(res, 404, "Not Found", MSG_404, "/api/does-not-exist");
    }

    @Test
    @DisplayName("AC-11: invalid register input gives 400 with vietnamese field errors")
    void ac11_invalidRegisterReturnsFieldErrors() throws Exception {
        String payload = json.writeValueAsString(Map.of(
            "email", "not-an-email", "password", "short", "displayName", "User"));

        MvcResult res = mvc.perform(post("/api/auth/register")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andReturn();

        assertInvalidRegister(res);
    }

    @Test
    @DisplayName("AC-11: field errors stay vietnamese when the client asks for another language")
    void ac11_fieldErrorsIgnoreClientLocale() throws Exception {
        String payload = json.writeValueAsString(Map.of(
            "email", "not-an-email", "password", "short", "displayName", "User"));

        MvcResult res = mvc.perform(post("/api/auth/register")
                .header("Accept-Language", "fr")
                .contentType(MediaType.APPLICATION_JSON)
                .content(payload))
            .andReturn();

        assertInvalidRegister(res);
    }

    @Test
    @DisplayName("AC-12: malformed json gives 400 without parser details")
    void ac12_malformedJsonReturns400() throws Exception {
        MvcResult res = mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\": "))
            .andReturn();

        assertErrorBody(res, 400, "Bad Request", MSG_400, "/api/auth/login");
        assertThat(body(res)).doesNotContain("JSON parse error");
        assertNoInternals(body(res));
    }

    @Test
    @DisplayName("AC-13: unexpected exception gives 500 with a generic message only")
    void ac13_unexpectedErrorReturnsGeneric500() throws Exception {
        String token = newUserToken();

        MvcResult res = mvc.perform(get("/api/test/boom").header("Authorization", "Bearer " + token)).andReturn();

        assertErrorBody(res, 500, "Internal Server Error", MSG_500, "/api/test/boom");
        assertThat(body(res))
            .doesNotContain("secret internal detail")
            .doesNotContain("IllegalStateException");
        assertNoInternals(body(res));
    }

    @Test
    @DisplayName("AC-18: unsupported method gives 405 with the generic 4xx message")
    void ac18_unsupportedMethodReturns405Body() throws Exception {
        String token = newUserToken();

        MvcResult res = mvc.perform(delete("/api/history").header("Authorization", "Bearer " + token)).andReturn();

        assertErrorBody(res, 405, "Method Not Allowed", MSG_OTHER_4XX, "/api/history");
    }

    private void assertInvalidRegister(MvcResult res) throws Exception {
        assertErrorBody(res, 400, "Bad Request", MSG_400, "/api/auth/register");

        JsonNode fieldErrors = readJson(res).get("fieldErrors");
        assertThat(fieldErrors).as("fieldErrors").isNotNull();
        List<String> pairs = new ArrayList<>();
        fieldErrors.forEach(e -> pairs.add(e.get("field").asText() + "=" + e.get("message").asText()));
        assertThat(pairs).contains(
            "email=Email không hợp lệ",
            "password=Độ dài phải từ 8 đến 72 ký tự");
        assertNoInternals(body(res));
    }

    private void assertErrorBody(MvcResult res, int status, String error, String message, String path) throws Exception {
        assertThat(res.getResponse().getStatus()).isEqualTo(status);
        assertThat(body(res)).as("error body").isNotBlank();
        JsonNode body = readJson(res);
        assertThat(body.get("status").asInt()).isEqualTo(status);
        assertThat(body.get("error").asText()).isEqualTo(error);
        assertThat(body.get("message").asText()).isEqualTo(message);
        assertThat(body.get("path").asText()).isEqualTo(path);
        assertThat(body.get("timestamp").asText()).matches("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?Z");
    }
}
