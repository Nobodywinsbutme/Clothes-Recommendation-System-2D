package com.group10.fashion.studio;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.group10.fashion.catalog.CatalogFileException;
import com.group10.fashion.catalog.CatalogLoader;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static com.group10.fashion.support.AiOutfitStub.BOTTOM_139798;
import static com.group10.fashion.support.AiOutfitStub.TOP_13;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

// Bộ all_outfits thật (418 món, 131 id vượt 2^63−1). Test 003/004 vẫn chạy trên DeepFashion,
// nên lớp này dọn sạch phần của mình và nạp lại DeepFashion khi xong.
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class AllOutfitsTest extends StudioTestBase {

    static final Path SEED = Path.of("../seed/all_outfits/items.jsonl");
    static final Path DEEPFASHION = Path.of("../seed/deepfashion/items.jsonl");

    static final String TOP = "9376089590910504884";       // top_031.png, red plaid
    static final String BOTTOM = "9488162235281855903";    // pants_008.png, dark indigo
    static final String LARGEST = "18390291703463254517";  // watch_005.png, accessory
    static final String MAX = "18446744073709551615";      // 2^64−1, id Qdrant lớn nhất
    static final String MAX_MINUS_1 = "18446744073709551614";
    static final String NOT_WRITTEN = "999999991";         // dòng 1 hợp lệ của file hỏng, không được ghi

    static final Path IMAGES;
    static final byte[] TOP_PNG = new byte[2048];

    static {
        new Random(31).nextBytes(TOP_PNG);
        try {
            IMAGES = Files.createTempDirectory("all-outfits-img");
            Files.write(IMAGES.resolve("top_031.png"), TOP_PNG);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void imageDir(DynamicPropertyRegistry registry) {
        registry.add("app.catalog.image-dir", IMAGES::toString);
    }

    @Autowired
    CatalogLoader loader;

    private boolean loaded;

    /** nạp all_outfits một lần; khi loader còn từ chối id lớn, mỗi test báo đúng lỗi đó */
    void loadAllOutfits() {
        if (!loaded) {
            assertThat(loader.load(SEED)).isEqualTo(418);
            loaded = true;
        }
    }

    // look trước (khóa ngoại), rồi các món của lớp này, rồi nạp lại DeepFashion để catalog_sync như cũ
    @AfterAll
    void restoreCatalog() throws IOException {
        jdbc.update("update looks set replaces_id = null");
        jdbc.update("delete from looks");
        List<String> ids = new ArrayList<>(seedIds());
        ids.addAll(List.of(MAX, MAX_MINUS_1, NOT_WRITTEN));
        jdbc.update("delete from catalog_items where id in (" + marks(ids) + ")", ids.toArray());
        loader.load(DEEPFASHION);
        Files.deleteIfExists(IMAGES.resolve("top_031.png"));
        Files.deleteIfExists(IMAGES);
    }

    @Test
    @DisplayName("AC-6: all_outfits is stored line by line, image mapped, accessories kept, reload changes nothing")
    void ac6_allOutfitsFileIsStoredLineByLine() throws Exception {
        loadAllOutfits();

        Map<String, List<Object>> expected = new HashMap<>();
        long accessories = 0;
        for (JsonNode n : seedLines()) {
            String image = n.get("image").asText();
            assertThat(image).startsWith("all_outfits/items/");
            List<String> attributes = new ArrayList<>();
            n.get("attributes").forEach(a -> attributes.add(a.asText()));
            expected.put(n.get("id").asText(), List.of("img/" + image.substring("all_outfits/items/".length()),
                n.get("category").asText(), n.get("category_type").asText(), attributes, n.get("color").asText()));
            if ("accessory".equals(n.get("category_type").asText())) {
                accessories++;
            }
        }
        Map<String, List<Object>> actual = rows(expected.keySet());

        assertThat(expected).hasSize(418);
        assertThat(actual).hasSize(418);
        List<String> different = expected.keySet().stream()
            .filter(id -> !expected.get(id).equals(actual.get(id)))
            .limit(5)
            .toList();
        assertThat(different).as("ids whose row differs from the file").isEmpty();
        assertThat(accessories).isPositive();
        assertThat(actual.values().stream().filter(r -> "accessory".equals(r.get(2))).count()).isEqualTo(accessories);

        String before = fingerprint(expected.keySet());
        assertThat(loader.load(SEED)).isEqualTo(418);
        assertThat(fingerprint(expected.keySet())).isEqualTo(before);
    }

    @Test
    @DisplayName("AC-7: the largest all_outfits id is found as a string; out of range, negative, leading zero give 404")
    void ac7_largeIdsAreFoundAndOddIdsAreNotFound() throws Exception {
        loadAllOutfits();

        MvcResult res = mvc.perform(get("/api/catalog/items/" + LARGEST)).andReturn();
        assertThat(res.getResponse().getStatus()).as(body(res)).isEqualTo(200);
        JsonNode item = readJson(res);
        assertThat(item.get("id").isTextual()).isTrue();
        assertThat(item.get("id").asText()).isEqualTo(LARGEST);
        assertThat(item.get("categoryType").asText()).isEqualTo("accessory");

        for (String id : List.of("18446744073709551616", "-1", "013")) {
            MvcResult r = mvc.perform(get("/api/catalog/items/" + id)).andReturn();
            assertThat(r.getResponse().getStatus()).as(id).isEqualTo(404);
            assertNoInternals(body(r));
        }
    }

    @Test
    @DisplayName("AC-7: seed ids up to 2^64-1 load as number or text; out of range or leading zero rejects the file")
    void ac7_seedIdsAreCheckedForRangeAndForm(@TempDir Path tmp) throws Exception {
        Path bounds = write(tmp, "bounds.jsonl", line(MAX, "img/x/max.jpg") + "\n"
            + line("\"" + MAX_MINUS_1 + "\"", "img/x/max-1.jpg"));
        assertThat(loader.load(bounds)).isEqualTo(2);
        assertThat(rows(List.of(MAX, MAX_MINUS_1))).containsOnlyKeys(MAX, MAX_MINUS_1);

        for (String badId : List.of("18446744073709551616", "\"013\"")) {
            int before = count();
            Path broken = write(tmp, "broken.jsonl", line(NOT_WRITTEN, "img/x/ok.jpg") + "\n"
                + line(badId, "img/x/bad.jpg"));

            assertThatThrownBy(() -> loader.load(broken))
                .as(badId)
                .isInstanceOf(CatalogFileException.class)
                .hasMessageContaining("line 2");
            assertThat(count()).as(badId).isEqualTo(before);
            assertThat(rows(List.of(NOT_WRITTEN))).as(badId).isEmpty();
        }
    }

    @Test
    @DisplayName("AC-7: ai answering an id with a leading zero or above 2^64-1 gives 502, no look stored")
    void ac7_oddIdsFromAiGive502() throws Exception {
        Account lan = newAccount();
        for (String badId : List.of("\"013\"", "18446744073709551616")) {
            AI.reply(200, "[" + TOP_13.replace("\"13\"", badId) + "," + BOTTOM_139798 + "]");

            MvcResult res = suggest(lan, "{\"answers\":{\"layout\":[\"Top + trousers\"]}}");

            assertThat(res.getResponse().getStatus()).as(badId + " " + body(res)).isEqualTo(502);
            assertNoInternals(body(res));
            assertThat(looksOf(lan)).as(badId).isZero();
        }
    }

    @Test
    @DisplayName("AC-8: ids above 2^63-1 go through suggest, refine and the board unchanged")
    void ac8_largeIdsGoThroughSuggestRefineAndBoard() throws Exception {
        loadAllOutfits();
        Account lan = newAccount();
        AI.reply(200, "[" + aiItem(TOP, "top") + "," + aiItem(BOTTOM, "bottom") + "]");

        JsonNode look = suggestOk(lan, "{\"answers\":{\"layout\":[\"Top + trousers\"]}}");
        assertThat(itemIds(look)).containsExactly(TOP, BOTTOM);
        assertThat(look.get("items").get(0).get("image").asText()).isEqualTo("img/top_031.png");

        String refineBody = json.writeValueAsString(Map.of(
            "answers", Map.of("layout", List.of("Top + trousers")),
            "previousId", look.get("id").asText(),
            "feedback", Map.of("reason", List.of("Color"))));
        JsonNode refined = suggestOk(lan, refineBody);

        JsonNode sent = AI.last();
        List<String> previous = new ArrayList<>();
        sent.get("previous").forEach(i -> {
            assertThat(i.get("id").isTextual()).isTrue();
            previous.add(i.get("id").asText());
        });
        assertThat(previous).containsExactly(TOP, BOTTOM);
        List<String> pairs = new ArrayList<>();
        sent.get("priorPairs").forEach(p -> pairs.add(p.asText()));
        assertThat(pairs).contains(TOP + "-" + BOTTOM);

        String refinedId = refined.get("id").asText();
        assertThat(itemIds(refined)).containsExactly(TOP, BOTTOM);
        saveOk(lan, refinedId, "Id lớn");
        JsonNode onBoard = find(board(lan), refinedId);
        assertThat(onBoard).isNotNull();
        assertThat(itemIds(onBoard)).containsExactly(TOP, BOTTOM);
    }

    @Test
    @DisplayName("AC-9: an all_outfits item exposes img/<file> and that photo is served from the image dir")
    void ac9_imageIsMappedAndServed() throws Exception {
        loadAllOutfits();

        MvcResult item = mvc.perform(get("/api/catalog/items/" + TOP)).andReturn();
        assertThat(item.getResponse().getStatus()).as(body(item)).isEqualTo(200);
        String image = readJson(item).get("image").asText();
        assertThat(image).isEqualTo("img/top_031.png");

        MvcResult photo = mvc.perform(get("/api/catalog/" + image)).andReturn();
        assertThat(photo.getResponse().getStatus()).isEqualTo(200);
        assertThat(photo.getResponse().getContentAsByteArray()).isEqualTo(TOP_PNG);
    }

    // helpers

    private List<JsonNode> seedLines() throws IOException {
        List<JsonNode> out = new ArrayList<>();
        for (String l : Files.readAllLines(SEED, StandardCharsets.UTF_8)) {
            if (!l.isBlank()) {
                out.add(json.readTree(l));
            }
        }
        return out;
    }

    private List<String> seedIds() throws IOException {
        return seedLines().stream().map(n -> n.get("id").asText()).toList();
    }

    /** món theo kiểu ai-service trả về, lấy từ dòng seed: id dạng chuỗi, ảnh img/<file> */
    private String aiItem(String id, String slot) throws IOException {
        JsonNode line = seedLines().stream().filter(n -> n.get("id").asText().equals(id)).findFirst().orElseThrow();
        ObjectNode n = json.createObjectNode();
        n.put("id", id);
        n.put("slot", slot);
        n.put("category", line.get("category").asText());
        n.put("color", line.get("color").asText());
        n.put("image", line.get("image").asText().replace("all_outfits/items/", "img/"));
        n.set("attributes", line.get("attributes"));
        return json.writeValueAsString(n);
    }

    private static List<String> itemIds(JsonNode look) {
        List<String> ids = new ArrayList<>();
        look.get("items").forEach(i -> {
            assertThat(i.get("id").isTextual()).isTrue();
            ids.add(i.get("id").asText());
        });
        return ids;
    }

    // [image, category, category_type, attributes, color] theo id, đọc id dạng chữ
    private Map<String, List<Object>> rows(Collection<String> ids) {
        Map<String, List<Object>> out = new LinkedHashMap<>();
        jdbc.query("select id, image, category, category_type, attributes, color from catalog_items where id in ("
            + marks(ids) + ")", rs -> {
                try {
                    out.put(rs.getString("id"), List.of(rs.getString("image"), rs.getString("category"),
                        rs.getString("category_type"),
                        json.readValue(rs.getString("attributes"), new TypeReference<List<String>>() {}),
                        rs.getString("color")));
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }, ids.toArray());
        return out;
    }

    private String fingerprint(Collection<String> ids) {
        return jdbc.queryForObject("""
            select concat(count(*), ':', coalesce(sum(crc32(concat_ws('|', id, image, category, category_type,
                   cast(attributes as char), color))), 0))
            from catalog_items where id in (""" + marks(ids) + ")", String.class, ids.toArray());
    }

    private int count() {
        return jdbc.queryForObject("select count(*) from catalog_items", Integer.class);
    }

    private static String marks(Collection<?> values) {
        return String.join(",", Collections.nCopies(values.size(), "?"));
    }

    private static String line(String rawId, String image) {
        return "{\"id\": " + rawId + ", \"image\": \"" + image
            + "\", \"category\": \"Blouse\", \"category_type\": \"upper\", \"attributes\": [], \"color\": \"blue\"}";
    }

    private static Path write(Path dir, String name, String content) throws IOException {
        return Files.writeString(dir.resolve(name), content + "\n", StandardCharsets.UTF_8);
    }
}
