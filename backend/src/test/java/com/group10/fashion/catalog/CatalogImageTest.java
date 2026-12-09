package com.group10.fashion.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.group10.fashion.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Random;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

// url decoding, ';' handling and encoded '..' happen in tomcat and the security firewall,
// so these run against a real port, not mockmvc
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class CatalogImageTest extends IntegrationTestBase {

    static final String SECRET = "top-secret-content-7f3a";
    static final Path ROOT;
    static final Path IMG;
    static final byte[] PLAIN;
    static final byte[] ENTITY_NAME;
    static final byte[] AMPERSAND_NAME;

    static {
        try {
            ROOT = Files.createTempDirectory("catalog-img-test");
            IMG = Files.createDirectories(ROOT.resolve("img"));
            // the file a traversal would try to reach: beside the image dir, not inside it
            Files.writeString(ROOT.resolve("secret.txt"), SECRET);
            PLAIN = image(IMG, "Sheer_Pleated-Front_Blouse/img_00000014.jpg", 1);
            ENTITY_NAME = image(IMG, "Ombr&eacute;_Dolman_Button-Down_Blouse/img_00000020.jpg", 2);
            AMPERSAND_NAME = image(IMG, "Sheer_Lace_&_Chiffon_Blouse/img_00000107.jpg", 3);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void imageDir(DynamicPropertyRegistry registry) {
        registry.add("app.catalog.image-dir", IMG::toString);
    }

    @AfterAll
    static void cleanUp() throws IOException {
        try (Stream<Path> files = Files.walk(ROOT)) {
            files.sorted(Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    @LocalServerPort
    int port;

    @Test
    @DisplayName("AC-9: an image is served without a token, as image/jpeg, byte for byte")
    void ac9_imageIsServed() throws Exception {
        HttpResponse<byte[]> res = fetch("/api/catalog/img/Sheer_Pleated-Front_Blouse/img_00000014.jpg", null);

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.headers().firstValue("Content-Type")).hasValueSatisfying(v -> assertThat(v).startsWith("image/jpeg"));
        assertThat(res.body()).isEqualTo(PLAIN);
    }

    @Test
    @DisplayName("AC-10: folder names with & and ; work with the url the frontend builds")
    void ac10_specialCharacterFoldersAreServed() throws Exception {
        HttpResponse<byte[]> entity = fetch("/api/catalog/img/Ombr%26eacute%3B_Dolman_Button-Down_Blouse/img_00000020.jpg", null);
        HttpResponse<byte[]> amp = fetch("/api/catalog/img/Sheer_Lace_%26_Chiffon_Blouse/img_00000107.jpg", null);

        assertThat(entity.statusCode()).isEqualTo(200);
        assertThat(entity.body()).isEqualTo(ENTITY_NAME);
        assertThat(amp.statusCode()).isEqualTo(200);
        assertThat(amp.body()).isEqualTo(AMPERSAND_NAME);
    }

    @Test
    @DisplayName("AC-11: a missing image gives 404 in the common format, no file system path")
    void ac11_missingImageReturns404() throws Exception {
        String path = "/api/catalog/img/No_Such_Folder/img_00000001.jpg";
        HttpResponse<byte[]> res = fetch(path, null);

        assertThat(res.statusCode()).isEqualTo(404);
        String text = new String(res.body(), StandardCharsets.UTF_8);
        JsonNode body = json.readTree(text);
        assertThat(body.get("status").asInt()).isEqualTo(404);
        assertThat(body.get("message").asText()).isEqualTo("Không tìm thấy");
        assertThat(body.get("path").asText()).isEqualTo(path);
        assertThat(text).doesNotContain(ROOT.getFileName().toString());
        assertNoInternals(text);
    }

    @Test
    @DisplayName("AC-12: '..' in any spelling never reaches a file outside the image dir")
    void ac12_traversalIsRefused() throws Exception {
        String[] paths = {
            "/api/catalog/img/../secret.txt",
            "/api/catalog/img/%2e%2e/secret.txt",
            "/api/catalog/img/%2E%2E%2Fsecret.txt",
            "/api/catalog/img/..%2fsecret.txt",
            "/api/catalog/img/Sheer_Pleated-Front_Blouse/../../secret.txt",
        };
        for (String path : paths) {
            HttpResponse<byte[]> res = fetch(path, null);

            assertThat(res.statusCode()).as(path).isBetween(400, 499);
            assertThat(new String(res.body(), StandardCharsets.UTF_8)).as(path).doesNotContain(SECRET);
        }
    }

    @Test
    @DisplayName("AC-13: a directory is not listed")
    void ac13_directoryIsNotListed() throws Exception {
        HttpResponse<byte[]> res = fetch("/api/catalog/img/Sheer_Pleated-Front_Blouse/", null);

        assertThat(res.statusCode()).isEqualTo(404);
        assertThat(new String(res.body(), StandardCharsets.UTF_8)).doesNotContain("img_00000014");
    }

    @Test
    @DisplayName("AC-14: a junk token does not block an image")
    void ac14_junkTokenOnImageIsIgnored() throws Exception {
        HttpResponse<byte[]> res = fetch("/api/catalog/img/Sheer_Pleated-Front_Blouse/img_00000014.jpg", "Bearer not-a-jwt");

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).isEqualTo(PLAIN);
    }

    // raw path, sent as written: java.net.URI keeps %-escapes and does not normalize '..'
    private HttpResponse<byte[]> fetch(String rawPath, String authorization) throws Exception {
        HttpRequest.Builder req = HttpRequest.newBuilder(URI.create("http://localhost:" + port + rawPath)).GET();
        if (authorization != null) {
            req.header("Authorization", authorization);
        }
        return HttpClient.newHttpClient().send(req.build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    // fake jpeg: real magic bytes, then seeded random content so every file differs
    private static byte[] image(Path dir, String relative, long seed) throws IOException {
        byte[] bytes = new byte[2048];
        new Random(seed).nextBytes(bytes);
        bytes[0] = (byte) 0xFF;
        bytes[1] = (byte) 0xD8;
        bytes[2] = (byte) 0xFF;
        Path file = dir.resolve(relative);
        Files.createDirectories(file.getParent());
        Files.write(file, bytes);
        return bytes;
    }
}
