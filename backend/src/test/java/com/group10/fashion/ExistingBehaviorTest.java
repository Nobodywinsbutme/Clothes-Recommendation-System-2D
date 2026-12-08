package com.group10.fashion;

import com.fasterxml.jackson.databind.JsonNode;
import com.group10.fashion.support.IntegrationTestBase;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// these behaviors already work; the tests make sure the new schema keeps them working
class ExistingBehaviorTest extends IntegrationTestBase {

    @Test
    @DisplayName("AC-4: register returns 201 with token and lowercased email, then login returns a token")
    void ac4_registerThenLogin() throws Exception {
        String suffix = UUID.randomUUID().toString().substring(0, 8);
        String mixedCase = "Khoi.AC4." + suffix + "@Example.com";

        MvcResult reg = register(mixedCase, "password123", "Khoi");
        assertThat(reg.getResponse().getStatus()).isEqualTo(201);
        JsonNode regBody = readJson(reg);
        assertThat(regBody.get("token").asText()).isNotBlank();
        assertThat(regBody.get("email").asText()).isEqualTo(mixedCase.toLowerCase());
        assertThat(regBody.get("displayName").asText()).isEqualTo("Khoi");

        MvcResult login = mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", mixedCase, "password", "password123"))))
            .andReturn();
        assertThat(login.getResponse().getStatus()).isEqualTo(200);
        assertThat(readJson(login).get("token").asText()).isNotBlank();
    }

    @Test
    @DisplayName("AC-5: me with a valid token returns that user")
    void ac5_meReturnsCurrentUser() throws Exception {
        String email = uniqueEmail();
        MvcResult reg = register(email, "password123", "Me User");
        String token = readJson(reg).get("token").asText();

        MvcResult me = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andReturn();

        assertThat(me.getResponse().getStatus()).isEqualTo(200);
        JsonNode body = readJson(me);
        assertThat(body.get("id").isNumber()).isTrue();
        assertThat(body.get("email").asText()).isEqualTo(email);
        assertThat(body.get("displayName").asText()).isEqualTo("Me User");
    }

    @Test
    @DisplayName("AC-6: saved outfit history is listed back with the same title and item ids")
    void ac6_historySaveThenList() throws Exception {
        String token = newUserToken();

        MvcResult save = mvc.perform(post("/api/history")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"title\":\"t\",\"itemIds\":[\"a\",\"b\"]}"))
            .andReturn();
        assertThat(save.getResponse().getStatus()).isEqualTo(201);

        MvcResult list = mvc.perform(get("/api/history").header("Authorization", "Bearer " + token)).andReturn();
        assertThat(list.getResponse().getStatus()).isEqualTo(200);
        JsonNode entries = readJson(list);
        assertThat(entries).hasSize(1);
        assertThat(entries.get(0).get("title").asText()).isEqualTo("t");
        assertThat(entries.get(0).get("itemIds").get(0).asText()).isEqualTo("a");
        assertThat(entries.get(0).get("itemIds").get(1).asText()).isEqualTo("b");
        assertThat(entries.get(0).get("itemIds")).hasSize(2);
    }

    @Test
    @DisplayName("NFR-3: vietnamese and emoji in display name survive a round trip")
    void nfr3_unicodeDisplayNameRoundTrip() throws Exception {
        String name = "Khôi 👕";
        MvcResult reg = register(uniqueEmail(), "password123", name);
        assertThat(reg.getResponse().getStatus()).isEqualTo(201);
        String token = readJson(reg).get("token").asText();

        MvcResult me = mvc.perform(get("/api/auth/me").header("Authorization", "Bearer " + token)).andReturn();

        assertThat(readJson(me).get("displayName").asText()).isEqualTo(name);
    }
}
