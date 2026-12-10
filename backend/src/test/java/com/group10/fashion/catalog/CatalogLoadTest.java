package com.group10.fashion.catalog;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.group10.fashion.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@ExtendWith(OutputCaptureExtension.class)
class CatalogLoadTest extends IntegrationTestBase {

    // surefire runs from backend/, same as `mvnw spring-boot:run`
    static final Path SEED = Path.of("../seed/deepfashion/items.jsonl");

    @Autowired
    CatalogLoader loader;

    @Autowired
    JdbcTemplate jdbc;

    @TempDir
    Path tmp;

    @Test
    @DisplayName("AC-1: every one of the 20,000 seed lines is stored field by field")
    void ac1_catalogEqualsSeedFile() throws Exception {
        Map<Long, List<Object>> expected = new HashMap<>();
        for (String line : seedLines()) {
            JsonNode n = json.readTree(line);
            expected.put(n.get("id").asLong(), fields(n));
        }
        Map<Long, List<Object>> actual = new HashMap<>();
        jdbc.query("select id, image, category, category_type, attributes, color from catalog_items", rs -> {
            actual.put(rs.getLong("id"), List.of(
                rs.getString("image"), rs.getString("category"), rs.getString("category_type"),
                readList(rs.getString("attributes")), rs.getString("color")));
        });

        assertThat(expected).hasSize(20_000);
        assertThat(actual).hasSize(20_000);
        List<Long> different = expected.entrySet().stream()
            .filter(e -> !e.getValue().equals(actual.get(e.getKey())))
            .map(Map.Entry::getKey)
            .limit(5)
            .toList();
        assertThat(different).as("ids whose row differs from the file").isEmpty();
    }

    @Test
    @DisplayName("AC-2: known items, an empty attribute list, a multi-word attribute and the largest id")
    void ac2_specificItemsAreStoredExactly() throws Exception {
        assertThat(row(13)).containsExactly(
            "img/Sheer_Pleated-Front_Blouse/img_00000014.jpg", "Blouse", "upper", List.of("summer"), "pink");
        assertThat(row(3530).get(3)).isEqualTo(List.of());

        @SuppressWarnings("unchecked")
        List<String> attrs = (List<String>) row(32823).get(3);
        assertThat(attrs).hasSize(7).contains("long sleeve");
        assertThat(attrs).isEqualTo(fields(json.readTree(seedLine(32823))).get(3));

        assertThat(row(288910)).isNotNull();
    }

    @Test
    @DisplayName("AC-3: loading the same file again changes nothing")
    void ac3_reloadingSameFileChangesNothing() {
        String before = snapshot();

        loader.load(SEED);

        assertThat(snapshot()).isEqualTo(before);
        assertThat(count()).isEqualTo(20_000);
    }

    @Test
    @DisplayName("AC-4: a changed item in the file is updated, nothing else moves")
    void ac4_changedItemIsUpdated() throws Exception {
        List<Object> old13 = row(13);
        String others = snapshotExcept(13);
        Path file = write("ac4.jsonl", withColor(seedLine(13), "red"));
        try {
            loader.load(file);

            List<Object> expected = new ArrayList<>(old13);
            expected.set(4, "red");
            assertThat(row(13)).isEqualTo(expected);
            assertThat(snapshotExcept(13)).isEqualTo(others);
            assertThat(count()).isEqualTo(20_000);
        } finally {
            restore();
        }
    }

    @Test
    @DisplayName("AC-5: an item missing from the file stays in the database")
    void ac5_itemMissingFromFileIsKept() throws Exception {
        String before = snapshot();
        List<Object> old13 = row(13);
        Path file = write("ac5.jsonl", seedLine(18));
        try {
            loader.load(file);

            assertThat(row(13)).isEqualTo(old13);
            assertThat(snapshot()).isEqualTo(before);
        } finally {
            restore();
        }
    }

    static Stream<Arguments> badSecondLines() {
        String longImage = "img/" + "a".repeat(248) + ".jpg";
        return Stream.of(
            Arguments.of("a-not-json", "{\"id\": 18, \"image\": "),
            Arguments.of("b-no-image", "{\"id\": 18, \"category\": \"Blouse\", \"category_type\": \"upper\", \"attributes\": [], \"color\": \"blue\"}"),
            Arguments.of("c-duplicate-id", "{\"id\": 13, \"image\": \"img/x/img_1.jpg\", \"category\": \"Blouse\", \"category_type\": \"upper\", \"attributes\": [], \"color\": \"blue\"}"),
            Arguments.of("d-attributes-not-list", "{\"id\": 18, \"image\": \"img/x/img_1.jpg\", \"category\": \"Blouse\", \"category_type\": \"upper\", \"attributes\": \"summer\", \"color\": \"blue\"}"),
            Arguments.of("e1-negative-id", "{\"id\": -5, \"image\": \"img/x/img_1.jpg\", \"category\": \"Blouse\", \"category_type\": \"upper\", \"attributes\": [], \"color\": \"blue\"}"),
            Arguments.of("e2-text-id", "{\"id\": \"abc\", \"image\": \"img/x/img_1.jpg\", \"category\": \"Blouse\", \"category_type\": \"upper\", \"attributes\": [], \"color\": \"blue\"}"),
            Arguments.of("f-image-too-long", "{\"id\": 18, \"image\": \"" + longImage + "\", \"category\": \"Blouse\", \"category_type\": \"upper\", \"attributes\": [], \"color\": \"blue\"}"));
    }

    @ParameterizedTest(name = "AC-6 ({0}): bad line 2 rejects the whole file")
    @MethodSource("badSecondLines")
    @DisplayName("AC-6: a malformed file is rejected as a whole and names the line")
    void ac6_malformedFileIsRejectedWhole(String name, String badLine) throws Exception {
        String before = snapshot();
        // line 1 is a valid change, so a partial write would show up in the snapshot
        Path file = write("bad-" + name + ".jsonl", withColor(seedLine(13), "red") + "\n" + badLine);

        assertThatThrownBy(() -> loader.load(file))
            .isInstanceOf(CatalogFileException.class)
            .hasMessageContaining(file.getFileName().toString())
            .hasMessageContaining("line 2");

        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-16: a restart with the same file skips loading, a changed file is stored")
    void ac16_startupSkipsUnchangedFileAndLoadsChangedOne(CapturedOutput output) throws Exception {
        CatalogStartupSync sameFile = new CatalogStartupSync(loader, SEED.toString());
        sameFile.run(null);
        String before = snapshot();

        int mark = output.length();
        sameFile.run(null);
        String log = output.toString().substring(mark);

        assertThat(log).contains("catalog up to date").doesNotContain("catalog loaded");
        assertThat(snapshot()).isEqualTo(before);

        List<String> lines = new ArrayList<>(seedLines());
        lines.set(lines.indexOf(seedLine(13)), withColor(seedLine(13), "red"));
        Path changed = write("changed-seed.jsonl", String.join("\n", lines));
        try {
            new CatalogStartupSync(loader, changed.toString()).run(null);

            assertThat(row(13).get(4)).isEqualTo("red");
        } finally {
            restore();
        }
    }

    @Test
    @DisplayName("AC-17: a missing or malformed seed at startup keeps the catalog and does not stop the app")
    void ac17_missingOrMalformedSeedKeepsCatalog(CapturedOutput output) throws Exception {
        String before = snapshot();

        Path missing = tmp.resolve("missing-seed.jsonl");
        int mark = output.length();
        assertThatCode(() -> new CatalogStartupSync(loader, missing.toString()).run(null))
            .doesNotThrowAnyException();
        assertThat(output.toString().substring(mark)).contains("WARN").contains("missing-seed.jsonl");
        assertThat(snapshot()).isEqualTo(before);

        Path broken = write("broken-seed.jsonl", seedLine(13) + "\n{not json");
        mark = output.length();
        assertThatCode(() -> new CatalogStartupSync(loader, broken.toString()).run(null))
            .doesNotThrowAnyException();
        assertThat(output.toString().substring(mark)).contains("ERROR").contains("broken-seed.jsonl").contains("line 2");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    @DisplayName("NFR-3: a full load takes at most 60 s, an unchanged start at most 5 s")
    void nfr3_loadTimes() throws Exception {
        try {
            jdbc.update("delete from catalog_items");
            jdbc.update("delete from catalog_sync");

            long t0 = System.nanoTime();
            loader.load(SEED);
            long fullMs = (System.nanoTime() - t0) / 1_000_000;

            t0 = System.nanoTime();
            new CatalogStartupSync(loader, SEED.toString()).run(null);
            long unchangedMs = (System.nanoTime() - t0) / 1_000_000;

            assertThat(count()).isEqualTo(20_000);
            assertThat(fullMs).as("full load ms").isLessThanOrEqualTo(60_000);
            assertThat(unchangedMs).as("unchanged start ms").isLessThanOrEqualTo(5_000);
        } finally {
            if (count() != 20_000) {
                restore();
            }
        }
    }

    // helpers

    private List<String> seedLines() throws IOException {
        return Files.readAllLines(SEED, StandardCharsets.UTF_8).stream().filter(l -> !l.isBlank()).toList();
    }

    private String seedLine(long id) throws IOException {
        for (String line : seedLines()) {
            if (json.readTree(line).get("id").asLong() == id) {
                return line;
            }
        }
        throw new IllegalArgumentException("no seed line for id " + id);
    }

    private String withColor(String line, String color) throws IOException {
        ObjectNode n = (ObjectNode) json.readTree(line);
        n.put("color", color);
        return json.writeValueAsString(n);
    }

    private List<Object> fields(JsonNode n) {
        List<String> attrs = new ArrayList<>();
        n.get("attributes").forEach(a -> attrs.add(a.asText()));
        return List.of(n.get("image").asText(), n.get("category").asText(), n.get("category_type").asText(),
            attrs, n.get("color").asText());
    }

    private List<String> readList(String jsonArray) {
        try {
            return json.readValue(jsonArray, new TypeReference<List<String>>() {});
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    // [image, category, category_type, attributes, color], or null when the id is not stored
    private List<Object> row(long id) {
        List<List<Object>> rows = jdbc.query(
            "select image, category, category_type, attributes, color from catalog_items where id = ?",
            (rs, i) -> List.of(rs.getString("image"), rs.getString("category"), rs.getString("category_type"),
                readList(rs.getString("attributes")), rs.getString("color")),
            id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private int count() {
        return jdbc.queryForObject("select count(*) from catalog_items", Integer.class);
    }

    private String snapshot() {
        return snapshotExcept(-1);
    }

    // cheap fingerprint of the whole table: row count + sum of per-row checksums
    private String snapshotExcept(long id) {
        return jdbc.queryForObject("""
            select concat(count(*), ':', coalesce(sum(crc32(concat_ws('|', id, image, category, category_type,
                   cast(attributes as char), color))), 0))
            from catalog_items where id <> ?""", String.class, id);
    }

    private Path write(String name, String content) throws IOException {
        return Files.writeString(tmp.resolve(name), content + "\n", StandardCharsets.UTF_8);
    }

    private void restore() {
        loader.load(SEED);
    }
}
