package com.group10.fashion.security;

import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Unit test cho token dùng sau đăng nhập; không cần Spring. */
@Tag("unit")
class JwtServiceTest {

    private static final String SECRET = "unit-test-secret-that-is-at-least-32-bytes-long";
    private static final String OTHER_SECRET = "another-secret-that-is-also-at-least-32-bytes!!";

    @Test
    @DisplayName("token tạo ra đọc lại đúng email")
    void roundTripReturnsEmail() {
        JwtService jwt = new JwtService(SECRET, 60_000);

        String token = jwt.generateToken(5L, "user@example.com");

        assertThat(jwt.extractEmail(token)).isEqualTo("user@example.com");
    }

    @Test
    @DisplayName("token hết hạn bị từ chối")
    void expiredTokenIsRejected() {
        JwtService expired = new JwtService(SECRET, -1_000);
        String token = expired.generateToken(5L, "user@example.com");

        assertThatThrownBy(() -> expired.extractEmail(token))
            .isInstanceOf(JwtException.class);
    }

    @Test
    @DisplayName("token ký bằng key khác bị từ chối")
    void tokenSignedWithAnotherKeyIsRejected() {
        JwtService issuer = new JwtService(SECRET, 60_000);
        JwtService verifier = new JwtService(OTHER_SECRET, 60_000);
        String token = issuer.generateToken(5L, "user@example.com");

        assertThatThrownBy(() -> verifier.extractEmail(token))
            .isInstanceOf(JwtException.class);
    }
}
