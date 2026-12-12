package com.group10.fashion.studio;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.group10.fashion.support.AiOutfitStub.BOTTOM_139798;
import static com.group10.fashion.support.AiOutfitStub.DRESS_198817;
import static com.group10.fashion.support.AiOutfitStub.TOP_13;
import static com.group10.fashion.support.AiOutfitStub.TOP_18;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class StudioSuggestTest extends StudioTestBase {

    static final String UUID_PATTERN = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";
    static final String NO_MATCH = "Không tìm được outfit phù hợp. Hãy thử đổi lựa chọn của bạn.";

    // chờ ai-service 2 giây thay vì 120 để test "chậm" chạy nhanh; giá trị 120 giây do NFR-1 test riêng
    @DynamicPropertySource
    static void shortTimeout(DynamicPropertyRegistry registry) {
        registry.add("app.ai-service.suggest-timeout", () -> "2s");
    }

    @Autowired
    PlatformTransactionManager txManager;

    @Test
    @DisplayName("AC-1: fresh suggest returns an unsaved look built from the catalog and sends the full request to ai")
    void ac1_freshSuggestReturnsLook() throws Exception {
        Account lan = newAccount();

        JsonNode look = suggestOk(lan, "{\"answers\":{\"layout\":[\"Top + trousers\"]}}");

        assertThat(fieldNames(look)).containsExactlyInAnyOrder(
            "id", "title", "description", "author", "items", "createdAt", "mine", "saved", "shared", "likes");
        assertThat(look.get("id").asText()).matches(UUID_PATTERN);
        assertThat(look.get("title").asText()).isEqualTo("Blouse + Jeans");
        assertThat(look.get("description").asText()).isEqualTo("pink Blouse + blue Jeans");
        assertThat(look.get("author").asText()).isEqualTo(lan.name());
        assertThat(look.get("createdAt").isTextual()).isTrue();
        assertThat(look.get("mine").asBoolean()).isTrue();
        assertThat(look.get("saved").asBoolean()).isFalse();
        assertThat(look.get("shared").asBoolean()).isFalse();
        assertThat(look.get("likes").asInt()).isZero();

        JsonNode items = look.get("items");
        assertThat(items).hasSize(2);
        assertItem(items.get(0), "13", "top", "Blouse", "pink",
            "img/Sheer_Pleated-Front_Blouse/img_00000014.jpg", List.of("summer"));
        assertItem(items.get(1), "139798", "bottom", "Jeans", "blue",
            "img/Mineral_Wash_Skinny_Jeans/img_00000014.jpg",
            List.of("acid", "destroyed", "distressed", "light", "mineral", "wash"));

        JsonNode sent = AI.last();
        assertThat(sent.get("answers")).isEqualTo(json.readTree("{\"layout\":[\"Top + trousers\"]}"));
        assertThat(sent.get("feedback")).isEqualTo(json.readTree("{}"));
        assertThat(sent.get("previous")).isEqualTo(json.readTree("[]"));
        assertThat(sent.get("priorPairs")).isEqualTo(json.readTree("[]"));
        assertThat(sent.get("preferences")).isEqualTo(json.readTree("[]"));
        assertThat(sent.get("popularity")).isEqualTo(json.readTree("{}"));

        assertThat(looksOf(lan)).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-2: a dress answer gives one item with slot dress")
    void ac2_dressLook() throws Exception {
        Account lan = newAccount();
        AI.reply(200, "[" + DRESS_198817 + "]");

        JsonNode look = suggestOk(lan, "{\"answers\":{\"layout\":[\"Dress\"]}}");

        assertThat(look.get("items")).hasSize(1);
        assertItem(look.get("items").get(0), "198817", "dress", "Dress", "white",
            "img/Open-Shoulder_Eyelash_Lace_Dress/img_00000021.jpg",
            List.of("lace", "lace trim", "shoulder", "sleeve", "trim"));
        assertThat(look.get("title").asText()).isEqualTo("Dress");
        assertThat(look.get("description").asText()).isEqualTo("white Dress");
    }

    @Test
    @DisplayName("AC-3: no token, missing or oversized answers, feedback without previousId, bad previousId are rejected before ai is called")
    void ac3_badRequestsNeverReachAi() throws Exception {
        Account lan = newAccount();

        MvcResult noToken = suggest(null, "{\"answers\":{\"layout\":[\"Dress\"]}}");
        assertThat(noToken.getResponse().getStatus()).isEqualTo(401);

        MvcResult missing = suggest(lan, "{}");
        assertThat(missing.getResponse().getStatus()).isEqualTo(400);
        JsonNode missingBody = readJson(missing);
        assertThat(missingBody.get("fieldErrors")).isNotEmpty();
        assertThat(missingBody.get("fieldErrors").toString()).contains("answers");

        Map<String, List<String>> tooManyKeys = new LinkedHashMap<>();
        for (int i = 0; i < 26; i++) {
            tooManyKeys.put("q" + i, List.of("a"));
        }
        List<String> tooManyValues = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            tooManyValues.add("v" + i);
        }
        List<String> bad = List.of(
            json.writeValueAsString(Map.of("answers", tooManyKeys)),
            json.writeValueAsString(Map.of("answers", Map.of("style", tooManyValues))),
            json.writeValueAsString(Map.of("answers", Map.of("style", List.of("x".repeat(101))))),
            "{\"answers\":{\"layout\":[\"Dress\"]},\"feedback\":{\"reason\":[\"Color\"]}}",
            "{\"answers\":{\"layout\":[\"Dress\"]},\"previousId\":\"not-a-uuid\",\"feedback\":{\"reason\":[\"Color\"]}}");
        for (String body : bad) {
            MvcResult res = suggest(lan, body);
            assertThat(res.getResponse().getStatus()).as(body).isEqualTo(400);
            assertThat(readJson(res).get("status").asInt()).as(body).isEqualTo(400);
            assertNoInternals(body(res));
        }

        assertThat(AI.count()).as("ai calls").isZero();
        assertThat(looksOf(lan)).isZero();

        // giới hạn đúng bằng mức cho phép thì vẫn nhận; danh sách rỗng cũng nhận
        Map<String, List<String>> atLimit = new LinkedHashMap<>();
        for (int i = 0; i < 24; i++) {
            atLimit.put("q" + i, List.of());
        }
        List<String> twentyValues = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            twentyValues.add("y".repeat(100));
        }
        atLimit.put("style", twentyValues);
        suggestOk(lan, json.writeValueAsString(Map.of("answers", atLimit)));
        assertThat(AI.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("AC-4: malformed ai answers give 502 and store nothing")
    void ac4_malformedAiAnswersGive502() throws Exception {
        Account lan = newAccount();
        String unknownBottom = BOTTOM_139798.replace("\"139798\"", "\"999999999\"");
        String sameIdAsBottom = TOP_13.replace("\"top\"", "\"bottom\"");
        String nonNumericTop = TOP_13.replace("\"13\"", "\"abc\"");
        Map<String, String> answers = new LinkedHashMap<>();
        answers.put("(a) id not in catalog", "[" + TOP_13 + "," + unknownBottom + "]");
        answers.put("(b) only a top", "[" + TOP_13 + "]");
        answers.put("(c) two tops", "[" + TOP_13 + "," + TOP_18 + "]");
        answers.put("(d) dress and bottom", "[" + DRESS_198817 + "," + BOTTOM_139798 + "]");
        answers.put("(e) empty", "[]");
        answers.put("(f) not json", "this is not json");
        answers.put("(g) same id twice", "[" + TOP_13 + "," + sameIdAsBottom + "]");
        answers.put("(h) non-numeric id", "[" + nonNumericTop + "," + BOTTOM_139798 + "]");

        for (Map.Entry<String, String> c : answers.entrySet()) {
            AI.reply(200, c.getValue());

            MvcResult res = suggest(lan, "{\"answers\":{\"layout\":[\"Top + trousers\"]}}");

            assertThat(res.getResponse().getStatus()).as(c.getKey()).isEqualTo(502);
            JsonNode body = readJson(res);
            assertThat(body.get("status").asInt()).as(c.getKey()).isEqualTo(502);
            assertThat(body.get("path").asText()).as(c.getKey()).isEqualTo("/api/studio/suggest");
            assertThat(body.get("message").asText()).as(c.getKey()).isNotBlank();
            assertNoInternals(body(res));
        }
        assertThat(AI.count()).isEqualTo(answers.size());
        assertThat(looksOf(lan)).isZero();
    }

    @Test
    @DisplayName("AC-5: ai 422 gives 422 with a Vietnamese message, ai 500 gives 502, slow ai gives 503, nothing stored")
    void ac5_aiFailuresAreMapped() throws Exception {
        Account lan = newAccount();
        String body = "{\"answers\":{\"layout\":[\"Top + trousers\"]}}";

        AI.reply(422, "{\"detail\":\"No matching top with an available photo. Try changing your preferences.\"}");
        MvcResult noMatch = suggest(lan, body);
        assertThat(noMatch.getResponse().getStatus()).isEqualTo(422);
        assertThat(readJson(noMatch).get("message").asText()).isEqualTo(NO_MATCH);
        assertThat(body(noMatch)).doesNotContain("No matching");
        assertNoInternals(body(noMatch));

        AI.reply(500, "{\"detail\":\"Traceback: qdrant at 10.0.0.5:6333\"}");
        MvcResult broken = suggest(lan, body);
        assertThat(broken.getResponse().getStatus()).isEqualTo(502);
        assertThat(body(broken)).doesNotContain("qdrant").doesNotContain("Traceback");
        assertNoInternals(body(broken));

        AI.replySlow(3500, "[" + TOP_13 + "," + BOTTOM_139798 + "]");
        long start = System.nanoTime();
        MvcResult slow = suggest(lan, body);
        long elapsedMs = (System.nanoTime() - start) / 1_000_000;
        assertThat(slow.getResponse().getStatus()).isEqualTo(503);
        assertThat(elapsedMs).as("elapsed ms").isLessThan(3500);
        assertNoInternals(body(slow));

        assertThat(looksOf(lan)).isZero();
    }

    @Test
    @DisplayName("AC-6: refine sends the previous answers, items, feedback and pair, and stores a new look")
    void ac6_refineSendsPreviousLook() throws Exception {
        Account lan = newAccount();
        String answersA = "{\"layout\":[\"Top + trousers\"],\"style\":[\"Casual\"]}";
        JsonNode l1 = suggestOk(lan, "{\"answers\":" + answersA + "}");
        String feedback = "{\"reason\":[\"Color\"],\"scope\":[\"Top\"],\"persistence\":[\"session\"]}";
        AI.reply(200, "[" + TOP_18 + "," + BOTTOM_139798 + "]");

        JsonNode l2 = suggestOk(lan, "{\"answers\":{\"layout\":[\"Dress\"]},\"previousId\":\""
            + l1.get("id").asText() + "\",\"feedback\":" + feedback + "}");

        JsonNode sent = AI.last();
        assertThat(sent.get("answers")).isEqualTo(json.readTree(answersA));
        assertThat(sent.get("previous")).isEqualTo(l1.get("items"));
        assertThat(sent.get("feedback")).isEqualTo(json.readTree(feedback));
        assertThat(texts(sent.get("priorPairs"))).contains("13-139798");
        assertThat(sent.get("preferences")).isEqualTo(json.readTree("[]"));
        assertThat(l2.get("id").asText()).matches(UUID_PATTERN).isNotEqualTo(l1.get("id").asText());
        assertThat(l2.get("items").get(0).get("id").asText()).isEqualTo("18");
        assertThat(looksOf(lan)).isEqualTo(2);
    }

    @Test
    @DisplayName("AC-7: refining a refined look sends the pairs of the whole chain")
    void ac7_chainPairs() throws Exception {
        Account lan = newAccount();
        String l1 = newLook(lan);
        String feedback = "{\"reason\":[\"Style\"],\"persistence\":[\"session\"]}";
        AI.reply(200, "[" + TOP_18 + "," + BOTTOM_139798 + "]");
        String l2 = suggestOk(lan, refine(l1, feedback)).get("id").asText();
        AI.reply(200, "[" + DRESS_198817 + "]");

        suggestOk(lan, refine(l2, feedback));

        assertThat(texts(AI.last().get("priorPairs"))).contains("18-139798", "13-139798");
        assertThat(looksOf(lan)).isEqualTo(3);
    }

    @Test
    @DisplayName("AC-8: previousId of another user's look or an unknown one gives 404 without calling ai")
    void ac8_previousOfOthersIsNotFound() throws Exception {
        Account lan = newAccount();
        Account minh = newAccount();
        String lansLook = newLook(lan);
        int callsBefore = AI.count();
        String feedback = "{\"reason\":[\"Color\"],\"persistence\":[\"session\"]}";

        for (String previous : List.of(lansLook, UUID.randomUUID().toString())) {
            MvcResult res = suggest(minh, refine(previous, feedback));

            assertThat(res.getResponse().getStatus()).as(previous).isEqualTo(404);
            assertThat(readJson(res).get("message").asText()).isEqualTo("Không tìm thấy");
            assertThat(body(res)).doesNotContain("Blouse");
        }
        assertThat(AI.count()).isEqualTo(callsBefore);
        assertThat(looksOf(minh)).isZero();
    }

    @Test
    @DisplayName("AC-9: lasting feedback is sent as a preference on later suggestions of the same user only")
    void ac9_lastingFeedbackBecomesPreference() throws Exception {
        Account lan = newAccount();
        Account minh = newAccount();
        JsonNode l1 = suggestOk(lan, "{\"answers\":{\"layout\":[\"Top + trousers\"]}}");
        String lasting = "{\"reason\":[\"Color\"],\"scope\":[\"Top\"],\"persistence\":[\"lasting\"]}";
        String session = "{\"reason\":[\"Style\"],\"persistence\":[\"session\"]}";
        AI.reply(200, "[" + TOP_18 + "," + BOTTOM_139798 + "]");
        String l2 = suggestOk(lan, refine(l1.get("id").asText(), lasting)).get("id").asText();
        AI.reply(200, "[" + DRESS_198817 + "]");
        suggestOk(lan, refine(l2, session));

        suggestOk(lan, "{\"answers\":{\"layout\":[\"Dress\"]}}");

        JsonNode prefs = AI.last().get("preferences");
        assertThat(prefs).hasSize(1);
        assertThat(prefs.get(0).get("items")).isEqualTo(l1.get("items"));
        assertThat(prefs.get(0).get("pair").asText()).isEqualTo("13-139798");
        assertThat(prefs.get(0).get("feedback")).isEqualTo(json.readTree(lasting));
        assertThat(AI.last().get("previous")).isEqualTo(json.readTree("[]"));

        suggestOk(minh, "{\"answers\":{\"layout\":[\"Dress\"]}}");
        assertThat(AI.last().get("preferences")).isEqualTo(json.readTree("[]"));
    }

    @Test
    @DisplayName("NFR-2: the database refuses to delete a catalog item used by a look; every look has items")
    void nfr2_lookItemsReferenceTheCatalog() throws Exception {
        Account lan = newAccount();
        newLook(lan);
        TransactionTemplate tx = new TransactionTemplate(txManager);

        // luôn rollback: nếu thiếu khóa ngoại, lệnh xóa thành công nhưng catalog chung vẫn còn nguyên
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            status.setRollbackOnly();
            jdbc.update("delete from catalog_items where id = 13");
        })).isInstanceOf(DataIntegrityViolationException.class);

        assertThat(jdbc.queryForObject("select count(*) from catalog_items where id = 13", Integer.class)).isEqualTo(1);
        Integer empty = jdbc.queryForObject(
            "select count(*) from looks l where not exists (select 1 from look_items i where i.look_id = l.id)",
            Integer.class);
        assertThat(empty).isZero();
    }

    // helpers

    private static String refine(String previousId, String feedback) {
        return "{\"answers\":{\"layout\":[\"Top + trousers\"]},\"previousId\":\"" + previousId
            + "\",\"feedback\":" + feedback + "}";
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        array.forEach(n -> out.add(n.asText()));
        return out;
    }

    static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }

    static void assertItem(JsonNode item, String id, String slot, String category, String color,
                           String image, List<String> attributes) {
        assertThat(fieldNames(item)).containsExactlyInAnyOrder("id", "slot", "category", "color", "image", "attributes");
        assertThat(item.get("id").isTextual()).as("id is a string").isTrue();
        assertThat(item.get("id").asText()).isEqualTo(id);
        assertThat(item.get("slot").asText()).isEqualTo(slot);
        assertThat(item.get("category").asText()).isEqualTo(category);
        assertThat(item.get("color").asText()).isEqualTo(color);
        assertThat(item.get("image").asText()).isEqualTo(image);
        assertThat(texts(item.get("attributes"))).isEqualTo(attributes);
    }
}
