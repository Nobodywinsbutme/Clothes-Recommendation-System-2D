package com.group10.fashion.auth;

import com.group10.fashion.auth.AuthDtos.AuthResponse;
import com.group10.fashion.auth.AuthDtos.LoginRequest;
import com.group10.fashion.auth.AuthDtos.RegisterRequest;
import com.group10.fashion.security.JwtService;
import com.group10.fashion.user.User;
import com.group10.fashion.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit test cho đăng ký/đăng nhập: chỉ mock repository, không cần Spring/MySQL. */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
class AuthControllerTest {

    @Mock
    UserRepository users;

    @Mock
    PasswordEncoder encoder;

    @Mock
    JwtService jwt;

    AuthController controller;

    @BeforeEach
    void setUp() {
        controller = new AuthController(users, encoder, jwt);
    }

    @Test
    @DisplayName("register: chuẩn hóa email/tên, băm mật khẩu, lưu user và trả token")
    void registerNormalizesHashesAndReturnsToken() {
        when(users.existsByEmail("an@example.com")).thenReturn(false);
        when(encoder.encode("password123")).thenReturn("hashed");
        User saved = new User("an@example.com", "hashed", "Ngọc An");
        ReflectionTestUtils.setField(saved, "id", 7L);
        when(users.save(any(User.class))).thenReturn(saved);
        when(jwt.generateToken(7L, "an@example.com")).thenReturn("token-7");

        AuthResponse response = controller.register(
            new RegisterRequest("  An@Example.COM  ", "password123", "  Ngọc An  "));

        assertThat(response).isEqualTo(new AuthResponse("token-7", "an@example.com", "Ngọc An"));

        ArgumentCaptor<User> stored = ArgumentCaptor.forClass(User.class);
        verify(users).save(stored.capture());
        assertThat(stored.getValue().getEmail()).isEqualTo("an@example.com");
        assertThat(stored.getValue().getPasswordHash()).isEqualTo("hashed");
        assertThat(stored.getValue().getDisplayName()).isEqualTo("Ngọc An");
        verify(encoder).encode("password123");
    }

    @Test
    @DisplayName("register: email đã tồn tại trả 409 và không lưu gì")
    void registerRejectsDuplicateEmail() {
        when(users.existsByEmail("an@example.com")).thenReturn(true);

        assertThatThrownBy(() -> controller.register(
            new RegisterRequest("An@Example.COM", "password123", "An")))
            .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(error.getReason()).isEqualTo("Email đã được sử dụng");
            });

        verify(users, never()).save(any(User.class));
        verifyNoInteractions(encoder, jwt);
    }

    @Test
    @DisplayName("login: email được chuẩn hóa, mật khẩu đúng thì trả token")
    void loginWithValidCredentialsReturnsToken() {
        User user = new User("user@example.com", "hashed", "User One");
        ReflectionTestUtils.setField(user, "id", 5L);
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(encoder.matches("password123", "hashed")).thenReturn(true);
        when(jwt.generateToken(5L, "user@example.com")).thenReturn("token-5");

        AuthResponse response = controller.login(
            new LoginRequest("  USER@Example.COM ", "password123"));

        assertThat(response).isEqualTo(new AuthResponse("token-5", "user@example.com", "User One"));
        verify(users).findByEmail("user@example.com");
        verify(encoder).matches("password123", "hashed");
    }

    @Test
    @DisplayName("login: sai mật khẩu trả 401 và không tạo token")
    void loginWithWrongPasswordGives401() {
        User user = new User("user@example.com", "hashed", "User One");
        when(users.findByEmail("user@example.com")).thenReturn(Optional.of(user));
        when(encoder.matches("wrong-password", "hashed")).thenReturn(false);

        assertThatThrownBy(() -> controller.login(
            new LoginRequest("USER@example.com", "wrong-password")))
            .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                assertThat(error.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
                assertThat(error.getReason()).isEqualTo("Email hoặc mật khẩu không đúng");
            });

        verifyNoInteractions(jwt);
    }

    @Test
    @DisplayName("login: email không tồn tại trả 401")
    void loginWithUnknownEmailGives401() {
        when(users.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> controller.login(
            new LoginRequest("nobody@example.com", "password123")))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));

        verifyNoInteractions(encoder, jwt);
    }
}
