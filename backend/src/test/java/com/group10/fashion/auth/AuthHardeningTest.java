package com.group10.fashion.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.group10.fashion.support.IntegrationTestBase;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MvcResult;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class AuthHardeningTest extends IntegrationTestBase {

    static final String MSG_401 = "Bạn chưa đăng nhập hoặc phiên đăng nhập đã hết hạn";
    static final String ME = "/api/auth/me";

    @Value("${app.jwt.secret}")
    String secret;

    @Autowired
    JdbcTemplate jdbc;

    @Test
    @DisplayName("AC-1: me without a token gives 401, not 500")
    void ac1_meWithoutTokenReturns401() throws Exception {
        MvcResult res = mvc.perform(get(ME)).andReturn();

        assertUnauthorized(res, ME);
    }

    @Test
    @DisplayName("AC-2: me with a malformed token gives 401")
    void ac2_meWithMalformedTokenReturns401() throws Exception {
        MvcResult res = mvc.perform(get(ME).header("Authorization", "Bearer not-a-jwt")).andReturn();

        assertUnauthorized(res, ME);
    }

    @Test
    @DisplayName("AC-2: me with an empty token after Bearer gives 401")
    void ac2_meWithEmptyBearerTokenReturns401() throws Exception {
        MvcResult res = mvc.perform(get(ME).header("Authorization", "Bearer ")).andReturn();

        assertUnauthorized(res, ME);
    }

    @Test
    @DisplayName("AC-3: me with an expired token gives 401")
    void ac3_meWithExpiredTokenReturns401() throws Exception {
        String email = registeredEmail();
        Date anHourAgo = new Date(System.currentTimeMillis() - 3_600_000);
        String expired = token(email, serverKey(), new Date(anHourAgo.getTime() - 60_000), anHourAgo);
        assertTokenBuilderWorks(email);

        MvcResult res = mvc.perform(get(ME).header("Authorization", "Bearer " + expired)).andReturn();

        assertUnauthorized(res, ME);
    }

    @Test
    @DisplayName("AC-4: me with a token signed by another secret gives 401")
    void ac4_meWithForeignSignatureReturns401() throws Exception {
        String email = registeredEmail();
        SecretKey foreign = Keys.hmacShaKeyFor(
            "some-other-secret-that-is-long-enough-32b".getBytes(StandardCharsets.UTF_8));
        String forged = token(email, foreign, new Date(), new Date(System.currentTimeMillis() + 3_600_000));
        assertTokenBuilderWorks(email);

        MvcResult res = mvc.perform(get(ME).header("Authorization", "Bearer " + forged)).andReturn();

        assertUnauthorized(res, ME);
    }

    @Test
    @DisplayName("AC-5: me with a valid token of a deleted user gives 401")
    void ac5_meWithTokenOfDeletedUserReturns401() throws Exception {
        String email = uniqueEmail();
        MvcResult reg = register(email, "password123", "Gone");
        String token = readJson(reg).get("token").asText();
        jdbc.update("delete from users where email = ?", email);

        MvcResult res = mvc.perform(get(ME).header("Authorization", "Bearer " + token)).andReturn();

        assertUnauthorized(res, ME);
    }

    @Test
    @DisplayName("AC-6: a valid token without the Bearer prefix gives 401")
    void ac6_tokenWithoutBearerPrefixReturns401() throws Exception {
        String token = newUserToken();

        MvcResult res = mvc.perform(get(ME).header("Authorization", token)).andReturn();

        assertUnauthorized(res, ME);
    }

    @Test
    @DisplayName("AC-7: unknown path under /api/auth without a token gives 401, not 404")
    void ac7_otherAuthPathNeedsToken() throws Exception {
        MvcResult res = mvc.perform(get("/api/auth/anything")).andReturn();

        assertUnauthorized(res, "/api/auth/anything");
    }

    @Test
    @DisplayName("AC-8: register and login stay public")
    void ac8_registerAndLoginArePublic() throws Exception {
        String email = uniqueEmail();
        assertThat(register(email, "password123", "Public").getResponse().getStatus()).isEqualTo(201);

        MvcResult login = mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", "password123"))))
            .andReturn();

        assertThat(login.getResponse().getStatus()).isEqualTo(200);
    }

    @Test
    @DisplayName("AC-9: health, ping-ai and actuator health never ask for a token")
    void ac9_healthEndpointsArePublic() throws Exception {
        for (String path : new String[] {"/api/health", "/api/ping-ai", "/actuator/health"}) {
            int status = mvc.perform(get(path)).andReturn().getResponse().getStatus();
            assertThat(status).as(path).isNotEqualTo(401);
        }
    }

    @Test
    @DisplayName("AC-10: a junk token does not block a public endpoint")
    void ac10_junkTokenOnPublicEndpointIsIgnored() throws Exception {
        MvcResult res = mvc.perform(get("/api/health").header("Authorization", "Bearer not-a-jwt")).andReturn();

        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        JsonNode body = readJson(res);
        assertThat(body.get("service").asText()).isEqualTo("backend");
        assertThat(body.get("status").asText()).isEqualTo("ok");
    }

    @Test
    @DisplayName("AC-12: 401 carries CORS headers for both dev origins")
    void ac12_unauthorizedHasCorsHeaders() throws Exception {
        for (String origin : new String[] {"http://localhost:3000", "http://127.0.0.1:3000"}) {
            MvcResult res = mvc.perform(get(ME).header("Origin", origin)).andReturn();

            assertThat(res.getResponse().getStatus()).as(origin).isEqualTo(401);
            assertThat(res.getResponse().getHeader("Access-Control-Allow-Origin")).as(origin).isEqualTo(origin);
        }
    }

    @Test
    @DisplayName("AC-13: cors preflight for me succeeds without a token")
    void ac13_preflightNeedsNoToken() throws Exception {
        MvcResult res = mvc.perform(options(ME)
                .header("Origin", "http://localhost:3000")
                .header("Access-Control-Request-Method", "GET"))
            .andReturn();

        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        assertThat(res.getResponse().getHeader("Access-Control-Allow-Origin")).isEqualTo("http://localhost:3000");
    }

    // every token failure must look the same to the client (NFR-1)
    private void assertUnauthorized(MvcResult res, String path) throws Exception {
        assertThat(res.getResponse().getStatus()).isEqualTo(401);
        JsonNode body = readJson(res);
        assertThat(body.get("status").asInt()).isEqualTo(401);
        assertThat(body.get("error").asText()).isEqualTo("Unauthorized");
        assertThat(body.get("message").asText()).isEqualTo(MSG_401);
        assertThat(body.get("path").asText()).isEqualTo(path);
        assertThat(body.has("timestamp")).isTrue();
        assertNoInternals(body(res));
    }

    private String registeredEmail() throws Exception {
        String email = uniqueEmail();
        assertThat(register(email, "password123", "Token User").getResponse().getStatus()).isEqualTo(201);
        return email;
    }

    // control: the same builder with the right key and a future expiry is accepted,
    // so a 401 above comes from the one thing we broke, not from a bad test token
    private void assertTokenBuilderWorks(String email) throws Exception {
        String good = token(email, serverKey(), new Date(), new Date(System.currentTimeMillis() + 3_600_000));
        int status = mvc.perform(get(ME).header("Authorization", "Bearer " + good)).andReturn().getResponse().getStatus();
        assertThat(status).as("control token").isEqualTo(200);
    }

    private SecretKey serverKey() {
        return Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    }

    private static String token(String email, SecretKey key, Date issuedAt, Date expiresAt) {
        return Jwts.builder()
            .subject(email)
            .issuedAt(issuedAt)
            .expiration(expiresAt)
            .signWith(key)
            .compact();
    }
}
