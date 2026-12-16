package com.group10.fashion.studio;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;

import static com.group10.fashion.support.AiOutfitStub.DRESS_198817;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

// Popularity tính trên toàn bộ DB, nên mỗi test bắt đầu với bảng looks rỗng.
// An toàn vì các lớp test chạy lần lượt và lớp studio nào cũng xóa hết look khi xong.
class PopularityTest extends StudioTestBase {

    static final String SUGGEST = "{\"answers\":{\"layout\":[\"Top + trousers\"]}}";

    @BeforeEach
    void emptyLooks() {
        jdbc.update("update looks set replaces_id = null");
        jdbc.update("delete from looks");
    }

    @Test
    @DisplayName("AC-9: one shared look loved by one user, seen by another: bonus 1/13 for its pair and items")
    void ac9_popularityOfOneLovedLook() throws Exception {
        Account u = newAccount();
        Account v = newAccount();
        Account w = newAccount();
        Account x = newAccount();
        String a = newLook(u); // áo 13 + quần 139798
        saveOk(u, a, "Đi chơi");
        shareOk(u, a);
        loveOk(v, a);
        impressionOk(w, a);

        suggestOk(x, SUGGEST);

        JsonNode popularity = AI.last().get("popularity");
        assertThat(keys(popularity)).containsExactlyInAnyOrder("pair:13-139798", "item:13", "item:139798");
        for (String key : keys(popularity)) {
            // L = 1 (V), N = 3 (U chủ look, V tim, W đã xem) → 1 / (10 + 3)
            assertThat(popularity.get(key).asDouble()).as(key).isCloseTo(1.0 / 13, within(1e-9));
        }
    }

    @Test
    @DisplayName("AC-10: nothing loved gives {}; only keys of loved looks are sent; a dress gives item and pair")
    void ac10_onlyLovedKeysAndDressPair() throws Exception {
        Account u = newAccount();
        Account v = newAccount();
        Account x = newAccount();
        String pair = newLook(u);
        saveOk(u, pair, "Không ai tim");
        shareOk(u, pair);

        suggestOk(x, SUGGEST);
        assertThat(AI.last().get("popularity")).isEqualTo(json.readTree("{}"));

        AI.reply(200, "[" + DRESS_198817 + "]");
        String dress = suggestOk(u, "{\"answers\":{\"layout\":[\"Dress\"]}}").get("id").asText();
        saveOk(u, dress, "Đầm");
        shareOk(u, dress);
        loveOk(v, dress);
        AI.reset();

        suggestOk(x, SUGGEST);

        JsonNode popularity = AI.last().get("popularity");
        assertThat(keys(popularity)).containsExactlyInAnyOrder("item:198817", "pair:198817");
        for (String key : keys(popularity)) {
            // L = 1 (V), N = 2 (U chủ look, V tim)
            assertThat(popularity.get(key).asDouble()).as(key).isCloseTo(1.0 / 12, within(1e-9));
        }
    }

    // helpers

    private void loveOk(Account who, String lookId) throws Exception {
        MvcResult res = mvc.perform(put("/api/studio/" + lookId + "/love")
            .header("Authorization", "Bearer " + who.token())
            .contentType(MediaType.APPLICATION_JSON).content("{\"liked\":true}")).andReturn();
        assertThat(res.getResponse().getStatus()).as(body(res)).isEqualTo(200);
    }

    private void impressionOk(Account who, String lookId) throws Exception {
        MvcResult res = mvc.perform(put("/api/studio/" + lookId + "/impression")
            .header("Authorization", "Bearer " + who.token())).andReturn();
        assertThat(res.getResponse().getStatus()).as(body(res)).isEqualTo(204);
    }

    private static List<String> keys(JsonNode object) {
        List<String> out = new ArrayList<>();
        object.fieldNames().forEachRemaining(out::add);
        return out;
    }
}
