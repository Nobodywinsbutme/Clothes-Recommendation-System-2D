package com.group10.fashion.studio;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

class LikesTest extends StudioTestBase {

    @Autowired
    StudioService studio;

    // Tim look mẫu không gắn với look nào, nên lệnh dọn look của lớp cha không xóa được.
    // Test 004 (đã khóa) chốt sampleCounts = {} nên phải dọn ở đây.
    @AfterAll
    static void removeSampleLikes() {
        JdbcTemplate root = new JdbcTemplate(
            new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
        Integer tables = root.queryForObject(
            "select count(*) from information_schema.tables where table_schema = database() and table_name = 'sample_likes'",
            Integer.class);
        if (tables != null && tables > 0) {
            root.update("delete from sample_likes");
        }
    }

    @Test
    @DisplayName("AC-1, AC-2: love twice counts once, unlove twice removes it, on both boards")
    void ac1_ac2_loveAndUnloveASharedLook() throws Exception {
        Account u = newAccount();
        Account v = newAccount();
        String s = sharedLook(u);

        for (int i = 0; i < 2; i++) {
            loveOk(v, s, true);
        }
        JsonNode vBoard = board(v);
        assertThat(liked(vBoard)).contains(s);
        assertThat(find(vBoard, s).get("likes").asInt()).isEqualTo(1);
        JsonNode uBoard = board(u);
        assertThat(find(uBoard, s).get("likes").asInt()).isEqualTo(1);
        assertThat(liked(uBoard)).doesNotContain(s);

        for (int i = 0; i < 2; i++) {
            loveOk(v, s, false);
        }
        vBoard = board(v);
        assertThat(liked(vBoard)).doesNotContain(s);
        assertThat(find(vBoard, s).get("likes").asInt()).isZero();
    }

    @Test
    @DisplayName("AC-3: an own unsaved look the owner loves is on the owner's board only")
    void ac3_ownLovedUnsavedLookIsVisibleToOwnerOnly() throws Exception {
        Account u = newAccount();
        Account v = newAccount();
        String f = newLook(u);

        loveOk(u, f, true);

        JsonNode uBoard = board(u);
        JsonNode look = find(uBoard, f);
        assertThat(look).as("own loved look on owner's board").isNotNull();
        assertThat(look.get("mine").asBoolean()).isTrue();
        assertThat(look.get("saved").asBoolean()).isFalse();
        assertThat(look.get("shared").asBoolean()).isFalse();
        assertThat(look.get("likes").asInt()).isEqualTo(1);
        assertThat(liked(uBoard)).contains(f);
        assertThat(find(board(v), f)).isNull();
        assertThat(find(board(null), f)).isNull();
    }

    @Test
    @DisplayName("AC-4: looks the caller may not see, unknown and malformed ids give 404, nothing stored")
    void ac4_forbiddenTargetsGive404() throws Exception {
        Account u = newAccount();
        Account v = newAccount();
        String saved = newLook(u);
        saveOk(u, saved, "Chỉ mình tôi");
        String unsaved = newLook(u);

        for (String id : List.of(saved, unsaved, UUID.randomUUID().toString(), "look-8", "look-0", "LOOK-3", "abc")) {
            MvcResult res = love(v, id, "{\"liked\":true}");

            assertThat(res.getResponse().getStatus()).as(id).isEqualTo(404);
            JsonNode body = readJson(res);
            assertThat(body.get("status").asInt()).as(id).isEqualTo(404);
            assertThat(body.get("path").asText()).as(id).isEqualTo("/api/studio/" + id + "/love");
            assertNoInternals(body(res));
        }
        assertThat(lovesOf(v)).isZero();
    }

    @Test
    @DisplayName("AC-5: no token gives 401, a bad body gives 400, nothing stored")
    void ac5_noTokenOrBadBodyIsRejected() throws Exception {
        Account u = newAccount();
        Account v = newAccount();
        String s = sharedLook(u);

        assertThat(love(null, s, "{\"liked\":true}").getResponse().getStatus()).isEqualTo(401);
        for (String body : List.of("{}", "{\"liked\":\"yes\"}", "{\"liked\":null}", "")) {
            MvcResult res = love(v, s, body);

            assertThat(res.getResponse().getStatus()).as("body <" + body + ">").isEqualTo(400);
            assertNoInternals(body(res));
        }
        assertThat(lovesOf(v)).isZero();
        assertThat(find(board(u), s).get("likes").asInt()).isZero();
    }

    @Test
    @DisplayName("AC-6: sample looks have exact counts, only loved samples appear, anonymous liked is empty")
    void ac6_sampleLooksAreCounted() throws Exception {
        jdbc.update("delete from sample_likes");
        Account v = newAccount();
        Account w = newAccount();

        loveOk(v, "look-3", true);
        loveOk(w, "look-3", true);
        loveOk(v, "look-5", true);

        JsonNode expected = json.readTree("{\"look-3\":2,\"look-5\":1}");
        for (Account who : new Account[] {v, w, null}) {
            assertThat(board(who).get("sampleCounts")).as(who == null ? "anonymous" : who.name()).isEqualTo(expected);
        }
        assertThat(liked(board(v))).contains("look-3", "look-5");
        assertThat(board(null).get("liked")).isEqualTo(json.readTree("[]"));

        loveOk(v, "look-5", false);
        assertThat(board(null).get("sampleCounts")).isEqualTo(json.readTree("{\"look-3\":2}"));

        loveOk(w, "look-6", false);
        assertThat(board(null).get("sampleCounts")).isEqualTo(json.readTree("{\"look-3\":2}"));
    }

    @Test
    @DisplayName("AC-7: three lovers give 3 on every board, the owner's love makes 4")
    void ac7_countIsDistinctUsersIncludingOwner() throws Exception {
        Account u = newAccount();
        String s = sharedLook(u);
        List<Account> lovers = List.of(newAccount(), newAccount(), newAccount());
        for (Account a : lovers) {
            loveOk(a, s, true);
        }

        for (Account who : new Account[] {null, lovers.get(0), u}) {
            assertThat(find(board(who), s).get("likes").asInt()).isEqualTo(3);
        }
        loveOk(u, s, true);
        assertThat(find(board(null), s).get("likes").asInt()).isEqualTo(4);
    }

    @Test
    @DisplayName("AC-8: impressions are stored once for own or shared looks; others give 404 or 401")
    void ac8_impressions() throws Exception {
        Account u = newAccount();
        Account v = newAccount();
        String s = sharedLook(u);
        String f = newLook(u);
        String saved = newLook(u);
        saveOk(u, saved, "Chưa chia sẻ");

        for (int i = 0; i < 2; i++) {
            MvcResult a = impression(v, s);
            assertThat(a.getResponse().getStatus()).isEqualTo(204);
            assertThat(a.getResponse().getContentAsString()).isEmpty();
            assertThat(impression(u, f).getResponse().getStatus()).isEqualTo(204);
        }
        assertThat(impressions(v, s)).isEqualTo(1);
        assertThat(impressions(u, f)).isEqualTo(1);

        for (String id : List.of(saved, UUID.randomUUID().toString(), "look-3")) {
            MvcResult res = impression(v, id);
            assertThat(res.getResponse().getStatus()).as(id).isEqualTo(404);
            assertNoInternals(body(res));
        }
        assertThat(jdbc.queryForObject(
            "select count(*) from look_impressions i join users x on x.id = i.user_id where x.email = ?",
            Integer.class, v.email())).isEqualTo(1);
        assertThat(impression(null, s).getResponse().getStatus()).isEqualTo(401);
    }

    @Test
    @DisplayName("AC-11: likes do not change the board order, newest first stays")
    void ac11_orderStaysNewestFirst() throws Exception {
        Account u = newAccount();
        String older = sharedLook(u);
        String newer = sharedLook(u);
        loveOk(newAccount(), older, true);
        loveOk(newAccount(), older, true);

        List<String> order = ids(board(null));
        assertThat(order).contains(older, newer);
        assertThat(order.indexOf(newer)).isLessThan(order.indexOf(older));
    }

    @Test
    @DisplayName("NFR-1: two simultaneous loves or impressions by the same user leave one row")
    void nfr1_parallelRequestsKeepOneRow() throws Exception {
        Account u = newAccount();
        String f = newLook(u);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            for (int round = 0; round < 20; round++) {
                studio.love(u.email(), f, false);
                jdbc.update("delete from look_impressions where look_id = ?", f);

                race(pool, () -> studio.love(u.email(), f, true));
                race(pool, () -> studio.impression(u.email(), f));

                assertThat(jdbc.queryForObject("select count(*) from look_likes where look_id = ?", Integer.class, f))
                    .as("round " + round).isEqualTo(1);
                assertThat(jdbc.queryForObject("select count(*) from look_impressions where look_id = ?", Integer.class, f))
                    .as("round " + round).isEqualTo(1);
            }
        } finally {
            pool.shutdownNow();
        }
    }

    // helpers

    /** hai luồng chờ ở vạch xuất phát rồi cùng chạy; lỗi trong luồng được ném lại ở đây */
    private static void race(ExecutorService pool, Runnable action) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> runs = new ArrayList<>();
        for (int i = 0; i < 2; i++) {
            runs.add(pool.submit(() -> {
                start.await();
                action.run();
                return null;
            }));
        }
        start.countDown();
        for (Future<?> run : runs) {
            run.get();
        }
    }

    private String sharedLook(Account owner) throws Exception {
        String id = newLook(owner);
        saveOk(owner, id, "Đi chơi");
        shareOk(owner, id);
        return id;
    }

    private MvcResult love(Account who, String lookId, String body) throws Exception {
        MockHttpServletRequestBuilder req = put("/api/studio/" + lookId + "/love")
            .contentType(MediaType.APPLICATION_JSON).content(body);
        if (who != null) {
            req.header("Authorization", "Bearer " + who.token());
        }
        return mvc.perform(req).andReturn();
    }

    private void loveOk(Account who, String lookId, boolean liked) throws Exception {
        MvcResult res = love(who, lookId, "{\"liked\":" + liked + "}");
        assertThat(res.getResponse().getStatus()).as(lookId + " " + body(res)).isEqualTo(200);
        assertThat(readJson(res)).isEqualTo(json.readTree("{\"liked\":" + liked + "}"));
    }

    private MvcResult impression(Account who, String lookId) throws Exception {
        MockHttpServletRequestBuilder req = put("/api/studio/" + lookId + "/impression");
        if (who != null) {
            req.header("Authorization", "Bearer " + who.token());
        }
        return mvc.perform(req).andReturn();
    }

    private static List<String> liked(JsonNode board) {
        List<String> out = new ArrayList<>();
        board.get("liked").forEach(id -> out.add(id.asText()));
        return out;
    }

    /** số tim (look và mẫu) mà người này đang giữ trong DB */
    private int lovesOf(Account who) {
        Integer looks = jdbc.queryForObject(
            "select count(*) from look_likes k join users x on x.id = k.user_id where x.email = ?", Integer.class, who.email());
        Integer samples = jdbc.queryForObject(
            "select count(*) from sample_likes k join users x on x.id = k.user_id where x.email = ?", Integer.class, who.email());
        return looks + samples;
    }

    private int impressions(Account who, String lookId) {
        return jdbc.queryForObject(
            "select count(*) from look_impressions i join users x on x.id = i.user_id where x.email = ? and i.look_id = ?",
            Integer.class, who.email(), lookId);
    }
}
