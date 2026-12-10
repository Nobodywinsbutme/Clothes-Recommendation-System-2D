package com.group10.fashion.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.group10.fashion.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

class CatalogItemApiTest extends IntegrationTestBase {

    @Test
    @DisplayName("AC-7: item 13 without a token, id as a string, exactly six fields")
    void ac7_itemLookupIsPublic() throws Exception {
        MvcResult res = mvc.perform(get("/api/catalog/items/13")).andReturn();

        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        JsonNode body = readJson(res);
        List<String> names = new ArrayList<>();
        body.fieldNames().forEachRemaining(names::add);
        assertThat(names).containsExactlyInAnyOrder("id", "image", "category", "categoryType", "attributes", "color");
        assertThat(body.get("id").isTextual()).as("id is a string").isTrue();
        assertThat(body.get("id").asText()).isEqualTo("13");
        assertThat(body.get("image").asText()).isEqualTo("img/Sheer_Pleated-Front_Blouse/img_00000014.jpg");
        assertThat(body.get("category").asText()).isEqualTo("Blouse");
        assertThat(body.get("categoryType").asText()).isEqualTo("upper");
        assertThat(body.get("attributes").isArray()).isTrue();
        assertThat(body.get("attributes")).hasSize(1);
        assertThat(body.get("attributes").get(0).asText()).isEqualTo("summer");
        assertThat(body.get("color").asText()).isEqualTo("pink");
    }

    @Test
    @DisplayName("AC-8: unknown, non-numeric, negative and overflowing ids give 404")
    void ac8_unknownIdsReturn404() throws Exception {
        for (String id : new String[] {"999999999", "abc", "-1", "99999999999999999999"}) {
            String path = "/api/catalog/items/" + id;
            MvcResult res = mvc.perform(get(path)).andReturn();

            assertThat(res.getResponse().getStatus()).as(path).isEqualTo(404);
            JsonNode body = readJson(res);
            assertThat(body.get("message").asText()).as(path).isEqualTo("Không tìm thấy");
            assertThat(body.get("path").asText()).as(path).isEqualTo(path);
            assertNoInternals(body(res));
        }
    }

    @Test
    @DisplayName("AC-14: a junk token does not block the item lookup")
    void ac14_junkTokenOnItemLookupIsIgnored() throws Exception {
        MvcResult res = mvc.perform(get("/api/catalog/items/13").header("Authorization", "Bearer not-a-jwt")).andReturn();

        assertThat(res.getResponse().getStatus()).isEqualTo(200);
        assertThat(readJson(res).get("id").asText()).isEqualTo("13");
    }

    @Test
    @DisplayName("AC-15: other catalog paths still need a token")
    void ac15_otherCatalogPathsNeedToken() throws Exception {
        MvcResult res = mvc.perform(get("/api/catalog/anything")).andReturn();

        assertThat(res.getResponse().getStatus()).isEqualTo(401);
    }
}
