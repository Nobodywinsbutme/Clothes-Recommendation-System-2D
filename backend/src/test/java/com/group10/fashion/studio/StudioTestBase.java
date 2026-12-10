package com.group10.fashion.studio;

import com.fasterxml.jackson.databind.JsonNode;
import com.group10.fashion.support.AiOutfitStub;
import com.group10.fashion.support.IntegrationTestBase;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

abstract class StudioTestBase extends IntegrationTestBase {

    static final AiOutfitStub AI = AiOutfitStub.start();

    @DynamicPropertySource
    static void aiService(DynamicPropertyRegistry registry) {
        registry.add("app.ai-service.url", AI::url);
    }

    @Autowired
    protected JdbcTemplate jdbc;

    record Account(String email, String name, String token) {}

    @BeforeEach
    void resetAi() {
        AI.reset();
    }

    // Test 003 (đã khóa) xóa hết catalog_items; look còn sót lại sẽ chặn lệnh đó qua khóa ngoại.
    // Nên mỗi lớp test studio dọn look của mình, không phụ thuộc thứ tự chạy các lớp.
    @AfterAll
    static void removeLooks() {
        JdbcTemplate root = new JdbcTemplate(
            new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()));
        Integer tables = root.queryForObject(
            "select count(*) from information_schema.tables where table_schema = database() and table_name = 'looks'",
            Integer.class);
        if (tables != null && tables > 0) {
            root.update("update looks set replaces_id = null");
            root.update("delete from looks");
        }
    }

    // helpers

    Account newAccount(String name) throws Exception {
        String email = uniqueEmail();
        MvcResult res = register(email, "password123", name);
        assertThat(res.getResponse().getStatus()).isEqualTo(201);
        return new Account(email, name, readJson(res).get("token").asText());
    }

    Account newAccount() throws Exception {
        return newAccount("Người dùng " + UUID.randomUUID().toString().substring(0, 8));
    }

    MvcResult suggest(Account who, String body) throws Exception {
        return send(post("/api/studio/suggest"), who, body);
    }

    /** gợi ý phải thành công; trả về Look */
    JsonNode suggestOk(Account who, String body) throws Exception {
        MvcResult res = suggest(who, body);
        assertThat(res.getResponse().getStatus()).as(body(res)).isEqualTo(200);
        return readJson(res);
    }

    /** tạo một look mới (áo 13 + quần 139798) và trả về id */
    String newLook(Account who) throws Exception {
        return suggestOk(who, "{\"answers\":{\"layout\":[\"Top + trousers\"]}}").get("id").asText();
    }

    MvcResult save(Account who, String lookId, String body) throws Exception {
        return send(put("/api/studio/" + lookId + "/save"), who, body);
    }

    void saveOk(Account who, String lookId, String title) throws Exception {
        MvcResult res = save(who, lookId, json.writeValueAsString(java.util.Map.of("title", title)));
        assertThat(res.getResponse().getStatus()).as(body(res)).isEqualTo(200);
    }

    MvcResult share(Account who, String lookId) throws Exception {
        return send(put("/api/studio/" + lookId + "/share"), who, "{}");
    }

    void shareOk(Account who, String lookId) throws Exception {
        MvcResult res = share(who, lookId);
        assertThat(res.getResponse().getStatus()).as(body(res)).isEqualTo(200);
    }

    /** board của người dùng, hoặc board ẩn danh khi who = null */
    JsonNode board(Account who) throws Exception {
        MockHttpServletRequestBuilder req = get("/api/studio");
        if (who != null) {
            req.header("Authorization", "Bearer " + who.token());
        }
        MvcResult res = mvc.perform(req).andReturn();
        assertThat(res.getResponse().getStatus()).as(body(res)).isEqualTo(200);
        return readJson(res);
    }

    static JsonNode find(JsonNode board, String lookId) {
        for (JsonNode look : board.get("looks")) {
            if (look.get("id").asText().equals(lookId)) {
                return look;
            }
        }
        return null;
    }

    static List<String> ids(JsonNode board) {
        List<String> ids = new ArrayList<>();
        board.get("looks").forEach(look -> ids.add(look.get("id").asText()));
        return ids;
    }

    /** số look đang lưu trong DB của người dùng này */
    int looksOf(Account who) {
        Integer n = jdbc.queryForObject(
            "select count(*) from looks l join users u on u.id = l.owner_id where u.email = ?",
            Integer.class, who.email());
        return n == null ? 0 : n;
    }

    private MvcResult send(MockHttpServletRequestBuilder req, Account who, String body) throws Exception {
        if (who != null) {
            req.header("Authorization", "Bearer " + who.token());
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(req).andReturn();
    }
}
