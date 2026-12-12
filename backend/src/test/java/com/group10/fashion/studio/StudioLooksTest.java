package com.group10.fashion.studio;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.group10.fashion.studio.StudioSuggestTest.assertItem;
import static com.group10.fashion.studio.StudioSuggestTest.fieldNames;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

class StudioLooksTest extends StudioTestBase {

    static final String GENERATED = "pink Blouse + blue Jeans";

    @Autowired
    Environment env;

    @Test
    @DisplayName("AC-10: saving trims the title and shows it on the board; saving again keeps createdAt and the first save time")
    void ac10_saveAndSaveAgain() throws Exception {
        Account lan = newAccount();
        JsonNode created = suggestOk(lan, "{\"answers\":{\"layout\":[\"Top + trousers\"]}}");
        String id = created.get("id").asText();

        MvcResult res = save(lan, id, "{\"title\":\"  Đi biển  \",\"description\":\"Mát mẻ\"}");

        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        assertThat(readJson(res)).isEqualTo(json.readTree("{\"saved\":true}"));
        JsonNode look = find(board(lan), id);
        assertThat(look).isNotNull();
        assertThat(look.get("title").asText()).isEqualTo("Đi biển");
        assertThat(look.get("description").asText()).isEqualTo("Mát mẻ");
        assertThat(look.get("saved").asBoolean()).isTrue();
        assertThat(look.get("mine").asBoolean()).isTrue();
        assertThat(look.get("shared").asBoolean()).isFalse();
        assertThat(look.get("createdAt").asText()).isEqualTo(created.get("createdAt").asText());
        Timestamp firstSave = savedAt(id);
        assertThat(firstSave).isNotNull();

        saveOk(lan, id, "Đi phố");

        JsonNode again = find(board(lan), id);
        assertThat(again.get("title").asText()).isEqualTo("Đi phố");
        assertThat(again.get("createdAt").asText()).isEqualTo(created.get("createdAt").asText());
        assertThat(savedAt(id)).isEqualTo(firstSave);
    }

    @Test
    @DisplayName("AC-11: save rejects bad titles and descriptions, hides other users' looks, needs a token")
    void ac11_saveValidationAndAccess() throws Exception {
        Account lan = newAccount();
        Account minh = newAccount();
        String id = newLook(lan);
        saveOk(lan, id, "Gốc");

        for (String body : List.of(
                "{\"title\":\"   \"}",
                "{}",
                json.writeValueAsString(Map.of("title", "t".repeat(81))),
                json.writeValueAsString(Map.of("title", "Ổn", "description", "d".repeat(301))))) {
            MvcResult res = save(lan, id, body);
            assertThat(res.getResponse().getStatus()).as(body).isEqualTo(400);
            assertThat(readJson(res).get("fieldErrors")).as(body).isNotEmpty();
            assertNoInternals(body(res));
        }
        assertThat(find(board(lan), id).get("title").asText()).isEqualTo("Gốc");

        for (String target : List.of(id, UUID.randomUUID().toString(), "not-a-uuid")) {
            MvcResult res = save(minh, target, "{\"title\":\"Của tôi\"}");
            assertThat(res.getResponse().getStatus()).as(target).isEqualTo(404);
            assertThat(readJson(res).get("message").asText()).isEqualTo("Không tìm thấy");
        }
        assertThat(save(null, id, "{\"title\":\"Ẩn danh\"}").getResponse().getStatus()).isEqualTo(401);
        assertThat(find(board(lan), id).get("title").asText()).isEqualTo("Gốc");

        // đúng giới hạn thì nhận; khoảng trắng hai đầu không tính vào độ dài
        MvcResult atLimit = save(lan, id, json.writeValueAsString(
            Map.of("title", "  " + "t".repeat(80) + "  ", "description", "d".repeat(300))));
        assertThat(atLimit.getResponse().getStatus()).as(body(atLimit)).isEqualTo(200);
        JsonNode look = find(board(lan), id);
        assertThat(look.get("title").asText()).isEqualTo("t".repeat(80));
        assertThat(look.get("description").asText()).isEqualTo("d".repeat(300));
    }

    @Test
    @DisplayName("AC-12: a missing or blank description shows the generated text, a custom one replaces it")
    void ac12_descriptionGeneratedOrCustom() throws Exception {
        Account lan = newAccount();
        String id = newLook(lan);

        saveOk(lan, id, "Không mô tả");
        assertThat(find(board(lan), id).get("description").asText()).isEqualTo(GENERATED);

        save(lan, id, "{\"title\":\"Trống\",\"description\":\"   \"}");
        assertThat(find(board(lan), id).get("description").asText()).isEqualTo(GENERATED);

        save(lan, id, "{\"title\":\"Tự viết\",\"description\":\"  Hợp đi làm  \"}");
        assertThat(find(board(lan), id).get("description").asText()).isEqualTo("Hợp đi làm");

        save(lan, id, "{\"title\":\"Lại trống\",\"description\":\"\"}");
        assertThat(find(board(lan), id).get("description").asText()).isEqualTo(GENERATED);
    }

    @Test
    @DisplayName("AC-13: a shared look is visible to others and anonymous users; unsaved gives 409, others' 404, no token 401")
    void ac13_share() throws Exception {
        Account lan = newAccount();
        Account minh = newAccount();
        String id = newLook(lan);
        saveOk(lan, id, "Cuối tuần");

        MvcResult res = share(lan, id);

        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        assertThat(readJson(res)).isEqualTo(json.readTree("{\"shared\":true}"));
        for (JsonNode board : List.of(board(minh), board(null))) {
            JsonNode look = find(board, id);
            assertThat(look).isNotNull();
            assertThat(look.get("mine").asBoolean()).isFalse();
            assertThat(look.get("shared").asBoolean()).isTrue();
            assertThat(look.get("author").asText()).isEqualTo(lan.name());
        }
        assertThat(share(lan, id).getResponse().getStatus()).as("share twice").isEqualTo(200);

        String unsaved = newLook(lan);
        MvcResult conflict = share(lan, unsaved);
        assertThat(conflict.getResponse().getStatus()).isEqualTo(409);
        assertThat(readJson(conflict).get("message").asText()).isNotBlank();
        assertNoInternals(body(conflict));
        assertThat(find(board(null), unsaved)).isNull();

        for (String target : List.of(id, unsaved, UUID.randomUUID().toString())) {
            assertThat(share(minh, target).getResponse().getStatus()).as(target).isEqualTo(404);
        }
        assertThat(share(null, id).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("AC-14: the board shows shared looks to everyone and saved looks to their owner, newest first")
    void ac14_boardVisibility() throws Exception {
        Account u = newAccount();
        Account v = newAccount();
        String uUnsaved = newLook(u);
        String uSaved = newLook(u);
        String uShared = newLook(u);
        saveOk(u, uSaved, "U đã lưu");
        saveOk(u, uShared, "U chia sẻ");
        shareOk(u, uShared);
        String vSaved = newLook(v);
        String vShared = newLook(v);
        saveOk(v, vSaved, "V đã lưu");
        saveOk(v, vShared, "V chia sẻ");
        shareOk(v, vShared);

        List<String> anonymous = ids(board(null));
        assertThat(anonymous).contains(uShared, vShared).doesNotContain(uUnsaved, uSaved, vSaved);

        List<String> ofU = ids(board(u));
        assertThat(ofU).contains(uSaved, uShared, vShared).doesNotContain(uUnsaved, vSaved);
        assertThat(ofU.indexOf(vShared)).isLessThan(ofU.indexOf(uShared));
        assertThat(ofU.indexOf(uShared)).isLessThan(ofU.indexOf(uSaved));
        assertThat(anonymous.indexOf(vShared)).isLessThan(anonymous.indexOf(uShared));
    }

    @Test
    @DisplayName("AC-15: board looks carry catalog item details; liked, sampleCounts and likes are empty until likes exist")
    void ac15_boardFields() throws Exception {
        Account lan = newAccount();
        String id = newLook(lan);
        saveOk(lan, id, "Đủ trường");
        shareOk(lan, id);

        for (Account who : new Account[] {lan, null}) {
            JsonNode board = board(who);
            assertThat(fieldNames(board)).containsExactlyInAnyOrder("looks", "liked", "sampleCounts");
            assertThat(board.get("liked")).isEqualTo(json.readTree("[]"));
            assertThat(board.get("sampleCounts")).isEqualTo(json.readTree("{}"));
            for (JsonNode look : board.get("looks")) {
                assertThat(look.get("likes").asInt()).isZero();
                for (JsonNode item : look.get("items")) {
                    assertThat(item.get("id").isTextual()).isTrue();
                    assertThat(item.get("image").asText()).startsWith("img/");
                }
            }
            JsonNode look = find(board, id);
            assertThat(fieldNames(look)).containsExactlyInAnyOrder(
                "id", "title", "description", "author", "items", "createdAt", "mine", "saved", "shared", "likes");
            assertItem(look.get("items").get(0), "13", "top", "Blouse", "pink",
                "img/Sheer_Pleated-Front_Blouse/img_00000014.jpg", List.of("summer"));
            assertItem(look.get("items").get(1), "139798", "bottom", "Jeans", "blue",
                "img/Mineral_Wash_Skinny_Jeans/img_00000014.jpg",
                List.of("acid", "destroyed", "distressed", "light", "mineral", "wash"));
        }
    }

    @Test
    @DisplayName("AC-16: a junk token on the board is treated as no token")
    void ac16_junkTokenGivesAnonymousBoard() throws Exception {
        Account lan = newAccount();
        String saved = newLook(lan);
        saveOk(lan, saved, "Chỉ mình tôi");

        MvcResult res = mvc.perform(get("/api/studio").header("Authorization", "Bearer not-a-jwt")).andReturn();

        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        JsonNode board = readJson(res);
        assertThat(ids(board)).isEqualTo(ids(board(null))).doesNotContain(saved);
        board.get("looks").forEach(look -> assertThat(look.get("mine").asBoolean()).isFalse());
    }

    @Test
    @DisplayName("AC-17: import answers imported=false and changes nothing; it needs a token")
    void ac17_importIsANoOp() throws Exception {
        Account lan = newAccount();
        List<String> before = ids(board(lan));

        MvcResult withBody = mvc.perform(post("/api/studio/import")
                .header("Authorization", "Bearer " + lan.token())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"looks\":[{\"id\":\"old-1\",\"title\":\"Cũ\",\"items\":[{\"id\":\"13\"}]}]}"))
            .andReturn();
        MvcResult noBody = mvc.perform(post("/api/studio/import")
                .header("Authorization", "Bearer " + lan.token()))
            .andReturn();

        for (MvcResult res : List.of(withBody, noBody)) {
            assertThat(res.getResponse().getStatus()).as(body(res)).isEqualTo(200);
            assertThat(readJson(res)).isEqualTo(json.readTree("{\"imported\":false}"));
        }
        assertThat(ids(board(lan))).isEqualTo(before);
        assertThat(looksOf(lan)).isZero();

        MvcResult noToken = mvc.perform(post("/api/studio/import")
                .contentType(MediaType.APPLICATION_JSON).content("{}"))
            .andReturn();
        assertThat(noToken.getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("NFR-1: without an override, suggest waits for ai-service at most 120 seconds")
    void nfr1_defaultSuggestTimeoutIs120s() {
        assertThat(env.getProperty("app.ai-service.suggest-timeout", Duration.class))
            .isEqualTo(Duration.ofSeconds(120));
    }

    private Timestamp savedAt(String id) {
        return jdbc.queryForObject("select saved_at from looks where id = ?", Timestamp.class, id);
    }
}
