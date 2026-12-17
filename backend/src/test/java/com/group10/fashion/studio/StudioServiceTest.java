package com.group10.fashion.studio;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group10.fashion.catalog.CatalogItem;
import com.group10.fashion.catalog.CatalogItemRepository;
import com.group10.fashion.studio.LookRepository.ItemRef;
import com.group10.fashion.studio.LookRepository.Lasting;
import com.group10.fashion.studio.LookRepository.NewLook;
import com.group10.fashion.studio.LookRepository.OwnedLook;
import com.group10.fashion.studio.StudioController.LookItemResponse;
import com.group10.fashion.studio.StudioController.LookResponse;
import com.group10.fashion.studio.StudioController.SaveRequest;
import com.group10.fashion.studio.StudioController.SuggestRequest;
import com.group10.fashion.user.User;
import com.group10.fashion.user.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit test cho suggest: mock repository/AI/transaction, không cần Spring/MySQL/AI thật. */
@ExtendWith(MockitoExtension.class)
@Tag("unit")
@SuppressWarnings("unchecked")
class StudioServiceTest {

    private static final String EMAIL = "lan@example.com";
    private static final long USER_ID = 7L;

    @Mock
    LookRepository looks;

    @Mock
    LikeRepository likes;

    @Mock
    CatalogItemRepository catalog;

    @Mock
    UserRepository users;

    @Mock
    AiOutfitClient ai;

    @Mock
    PlatformTransactionManager transactions;

    private final ObjectMapper json = new ObjectMapper();
    private StudioService service;
    private User user;

    @BeforeEach
    void setUp() {
        service = new StudioService(looks, likes, catalog, users, ai, transactions, json);
        user = new User(EMAIL, "hashed", "Lan");
        ReflectionTestUtils.setField(user, "id", USER_ID);
    }

    private void signedIn() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(looks.lasting(USER_ID)).thenReturn(List.of());
    }

    private static CatalogItem blouse() {
        return new CatalogItem("13", "img/Sheer_Pleated-Front_Blouse/img_00000014.jpg",
            "Blouse", "top", List.of("summer"), "pink");
    }

    private static CatalogItem jeans() {
        return new CatalogItem("139798", "img/Mineral_Wash_Skinny_Jeans/img_00000014.jpg",
            "Jeans", "bottom", List.of("acid", "destroyed", "distressed", "light", "mineral", "wash"),
            "blue");
    }

    private static CatalogItem dress() {
        return new CatalogItem("198817", "img/Open-Shoulder_Eyelash_Lace_Dress/img_00000021.jpg",
            "Dress", "dress", List.of("lace", "lace trim"), "white");
    }

    private static Map<String, CatalogItem> topAndBottom() {
        return Map.of("13", blouse(), "139798", jeans());
    }

    @Test
    void dressWithAccessoriesKeepsGarmentFirst() throws Exception {
        signedIn();
        when(ai.outfits(any())).thenReturn(json.readTree("""
            [{"id":"22","slot":"bag"},{"id":"198817","slot":"dress"},
             {"id":"21","slot":"shoes"},{"id":"23","slot":"accessory"}]
            """));
        when(catalog.findByIds(any())).thenReturn(Map.of(
            "198817", dress(),
            "21", new CatalogItem("21", "img/shoes.png", "shoes", "footwear", List.of(), "white"),
            "22", new CatalogItem("22", "img/bag.png", "bag", "accessory", List.of(), "black"),
            "23", new CatalogItem("23", "img/watch.png", "watch", "accessory", List.of(), "gold")));
        LookResponse result = service.suggest(EMAIL,
            new SuggestRequest(Map.of("layout", List.of("Dress")), null, null));
        assertThat(result.items()).extracting(LookItemResponse::slot)
            .containsExactly("dress", "shoes", "bag", "accessory");
    }

    @Test
    @DisplayName("suggest: gửi câu trả lời cho AI, kiểm tra catalog rồi lưu look")
    void suggestStoresOutfitReturnedByAi() throws Exception {
        signedIn();
        when(ai.outfits(any())).thenReturn(json.readTree("""
            [{"id":"13","slot":"top"},{"id":"139798","slot":"bottom"}]
            """));
        when(catalog.findByIds(any())).thenReturn(topAndBottom());
        SuggestRequest request = new SuggestRequest(
            Map.of("layout", List.of("Top + trousers"), "occasion", List.of("Work")), null, null);

        LookResponse response = service.suggest(EMAIL, request);

        assertThat(response.id()).isNotBlank();
        assertThat(response.title()).isEqualTo("Blouse + Jeans");
        assertThat(response.description()).isEqualTo("pink Blouse + blue Jeans");
        assertThat(response.author()).isEqualTo("Lan");
        assertThat(response.mine()).isTrue();
        assertThat(response.saved()).isFalse();
        assertThat(response.shared()).isFalse();
        assertThat(response.likes()).isZero();
        assertThat(response.createdAt()).isNotNull();
        assertThat(response.items()).containsExactly(
            new LookItemResponse("13", "top", "Blouse", "pink",
                "img/Sheer_Pleated-Front_Blouse/img_00000014.jpg", List.of("summer")),
            new LookItemResponse("139798", "bottom", "Jeans", "blue",
                "img/Mineral_Wash_Skinny_Jeans/img_00000014.jpg",
                List.of("acid", "destroyed", "distressed", "light", "mineral", "wash")));

        ArgumentCaptor<Map<String, Object>> aiRequest = ArgumentCaptor.forClass(Map.class);
        verify(ai).outfits(aiRequest.capture());
        Map<String, Object> sent = aiRequest.getValue();
        assertThat(((JsonNode) sent.get("answers")).get("layout").get(0).asText())
            .isEqualTo("Top + trousers");
        assertThat(((JsonNode) sent.get("feedback")).isEmpty()).isTrue();
        assertThat(sent.get("previous")).isEqualTo(List.of());
        assertThat(sent.get("priorPairs")).isEqualTo(List.of());
        assertThat(sent.get("preferences")).isEqualTo(List.of());
        assertThat(sent.get("popularity")).isEqualTo(Map.of());

        ArgumentCaptor<NewLook> stored = ArgumentCaptor.forClass(NewLook.class);
        verify(looks).insert(stored.capture());
        NewLook look = stored.getValue();
        assertThat(look.ownerId()).isEqualTo(USER_ID);
        assertThat(look.title()).isEqualTo("Blouse + Jeans");
        assertThat(look.replacesId()).isNull();
        assertThat(look.lasting()).isFalse();
        assertThat(json.readTree(look.answers())).isEqualTo(json.valueToTree(request.answers()));
        assertThat(look.feedback()).isEqualTo("{}");
        assertThat(look.items()).containsExactly(
            new ItemRef(0, "top", "13"), new ItemRef(1, "bottom", "139798"));
    }

    @Test
    @DisplayName("suggest: layout Dress trả về đúng một món slot dress")
    void suggestDressReturnsOneItem() throws Exception {
        signedIn();
        when(ai.outfits(any())).thenReturn(json.readTree("""
            [{"id":"198817","slot":"dress"}]
            """));
        when(catalog.findByIds(any())).thenReturn(Map.of("198817", dress()));

        LookResponse response = service.suggest(EMAIL,
            new SuggestRequest(Map.of("layout", List.of("Dress")), null, null));

        assertThat(response.title()).isEqualTo("Dress");
        assertThat(response.description()).isEqualTo("white Dress");
        assertThat(response.items()).containsExactly(
            new LookItemResponse("198817", "dress", "Dress", "white",
                "img/Open-Shoulder_Eyelash_Lace_Dress/img_00000021.jpg",
                List.of("lace", "lace trim")));
    }

    @Test
    @DisplayName("suggest: previousId khôi phục câu trả lời cũ và ghi nhận feedback lasting")
    void refiningOwnedLookRestoresAnswersAndMarksLasting() throws Exception {
        signedIn();
        UUID previousId = UUID.randomUUID();
        String previousAnswers = "{\"layout\":[\"Top + trousers\"],\"style\":[\"Elegant\"]}";
        when(looks.findOwned(previousId.toString(), USER_ID))
            .thenReturn(Optional.of(new OwnedLook(previousId.toString(), previousAnswers, "{}")));
        when(looks.items(List.of(previousId.toString()))).thenReturn(Map.of(previousId.toString(),
            List.of(new ItemRef(0, "top", "13"), new ItemRef(1, "bottom", "139798"))));
        when(looks.chainPairs(previousId.toString(), USER_ID)).thenReturn(List.of("13-139798"));
        when(catalog.findByIds(any())).thenReturn(topAndBottom());
        when(ai.outfits(any())).thenReturn(json.readTree("""
            [{"id":"13","slot":"top"},{"id":"139798","slot":"bottom"}]
            """));
        Map<String, List<String>> feedback = Map.of(
            "reason", List.of("Color"),
            "scope", List.of("Top"),
            "persistence", List.of("lasting"));

        LookResponse response = service.suggest(EMAIL,
            new SuggestRequest(Map.of("layout", List.of("Dress")), previousId, feedback));

        ArgumentCaptor<Map<String, Object>> aiRequest = ArgumentCaptor.forClass(Map.class);
        verify(ai).outfits(aiRequest.capture());
        Map<String, Object> sent = aiRequest.getValue();
        assertThat(sent.get("answers")).isEqualTo(json.readTree(previousAnswers));
        assertThat(sent.get("feedback")).isEqualTo(json.valueToTree(feedback));
        assertThat(sent.get("priorPairs")).isEqualTo(List.of("13-139798"));
        List<Map<String, Object>> previous = (List<Map<String, Object>>) sent.get("previous");
        assertThat(previous).hasSize(2);
        assertThat(previous.get(0)).containsEntry("id", "13").containsEntry("slot", "top")
            .containsEntry("category", "Blouse").containsEntry("color", "pink");
        assertThat(previous.get(1)).containsEntry("id", "139798").containsEntry("slot", "bottom");

        ArgumentCaptor<NewLook> stored = ArgumentCaptor.forClass(NewLook.class);
        verify(looks).insert(stored.capture());
        assertThat(stored.getValue().replacesId()).isEqualTo(previousId.toString());
        assertThat(stored.getValue().lasting()).isTrue();
        assertThat(json.readTree(stored.getValue().answers())).isEqualTo(json.readTree(previousAnswers));
        assertThat(json.readTree(stored.getValue().feedback())).isEqualTo(json.valueToTree(feedback));
        assertThat(response.id()).isEqualTo(stored.getValue().id());
        assertThat(response.id()).isNotEqualTo(previousId.toString());
    }

    @Test
    @DisplayName("suggest: AI trả outfit không hợp lệ thì 502 và không lưu")
    void invalidAiOutfitGives502AndStoresNothing() throws Exception {
        signedIn();
        when(ai.outfits(any())).thenReturn(json.readTree("""
            [{"id":"13","slot":"top"}]
            """));

        assertThatThrownBy(() -> service.suggest(EMAIL,
            new SuggestRequest(Map.of("layout", List.of("Top + trousers")), null, null)))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode().value()).isEqualTo(502));

        verify(looks, never()).insert(any(NewLook.class));
    }

    @Test
    @DisplayName("suggest: catalog thiếu món AI trả về thì 502 và không lưu")
    void missingCatalogItemGives502AndStoresNothing() throws Exception {
        signedIn();
        when(ai.outfits(any())).thenReturn(json.readTree("""
            [{"id":"13","slot":"top"},{"id":"139798","slot":"bottom"}]
            """));
        when(catalog.findByIds(any())).thenReturn(Map.of("13", blouse()));

        assertThatThrownBy(() -> service.suggest(EMAIL,
            new SuggestRequest(Map.of("layout", List.of("Top + trousers")), null, null)))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode().value()).isEqualTo(502));

        verify(looks, never()).insert(any(NewLook.class));
    }

    @Test
    @DisplayName("suggest: user không còn tồn tại thì 401 và không gọi AI")
    void unknownUserGives401() {
        when(users.findByEmail("ghost@example.com")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.suggest("ghost@example.com",
            new SuggestRequest(Map.of(), null, null)))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED));

        verifyNoInteractions(ai);
        verify(looks, never()).insert(any(NewLook.class));
    }

    @Test
    @DisplayName("suggest: previousId không thuộc người dùng thì 404 và không gọi AI")
    void previousIdOfAnotherUserGives404() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        UUID previousId = UUID.randomUUID();
        when(looks.findOwned(previousId.toString(), USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.suggest(EMAIL,
            new SuggestRequest(Map.of("layout", List.of("Dress")), previousId, null)))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));

        verifyNoInteractions(ai);
        verify(looks, never()).insert(any(NewLook.class));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @ValueSource(strings = {
        "[]",
        "[{\"id\":\"13\",\"slot\":\"top\"}]",
        "[{\"id\":\"13\",\"slot\":\"top\"},{\"id\":\"18\",\"slot\":\"top\"}]",
        "[{\"id\":\"13\",\"slot\":\"top\"},{\"id\":\"13\",\"slot\":\"top\"}]",
        "[{\"id\":\"13\",\"slot\":\"top\"},{\"id\":\"139798\",\"slot\":\"bottom\"},{\"id\":\"198817\",\"slot\":\"dress\"}]",
        "[{\"id\":\"abc\",\"slot\":\"top\"},{\"id\":\"139798\",\"slot\":\"bottom\"}]",
        "[{\"id\":\"13\"},{\"id\":\"139798\",\"slot\":\"bottom\"}]",
        "[{\"id\":\"13\",\"slot\":\"top\"},{\"id\":\"13\",\"slot\":\"bottom\"}]"
    })
    @DisplayName("suggest: AI trả outfit sai cấu trúc thì 502 và không lưu")
    void malformedAiOutfitsGive502(String aiAnswer) throws Exception {
        signedIn();
        when(ai.outfits(any())).thenReturn(json.readTree(aiAnswer));

        assertThatThrownBy(() -> service.suggest(EMAIL,
            new SuggestRequest(Map.of("layout", List.of("Top + trousers")), null, null)))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode().value()).isEqualTo(502));

        verify(looks, never()).insert(any(NewLook.class));
    }

    @Test
    @DisplayName("save: title được trim, description trống được lưu null")
    void saveTrimsTitleAndStoresBlankDescriptionAsNull() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(looks.save(eq("look-1"), eq(USER_ID), eq("My look"), isNull(), any(Instant.class)))
            .thenReturn(1);

        service.save(EMAIL, "look-1", new SaveRequest("  My look  ", "   "));

        verify(looks).save(eq("look-1"), eq(USER_ID), eq("My look"), isNull(), any(Instant.class));
    }

    @Test
    @DisplayName("save: look không tồn tại thì 404")
    void saveMissingLookGives404() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(looks.save(eq("missing"), eq(USER_ID), eq("My look"), isNull(), any(Instant.class)))
            .thenReturn(0);

        assertThatThrownBy(() -> service.save(EMAIL, "missing", new SaveRequest("My look", null)))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("share: look chưa lưu của chính mình thì 409")
    void shareUnsavedOwnLookGives409() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(looks.share(eq("look-1"), eq(USER_ID), any(Instant.class))).thenReturn(0);
        when(looks.owns("look-1", USER_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.share(EMAIL, "look-1"))
            .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                assertThat(error.getReason()).isEqualTo(StudioService.SAVE_FIRST);
            });
    }

    @Test
    @DisplayName("share: look không thuộc người dùng thì 404")
    void shareUnknownOrForeignLookGives404() {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        when(looks.share(eq("look-1"), eq(USER_ID), any(Instant.class))).thenReturn(0);
        when(looks.owns("look-1", USER_ID)).thenReturn(false);

        assertThatThrownBy(() -> service.share(EMAIL, "look-1"))
            .isInstanceOfSatisfying(ResponseStatusException.class, error ->
                assertThat(error.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    @DisplayName("suggest: feedback lasting của user được gửi thành preferences cho AI")
    void lastingFeedbackIsSentAsPreferences() throws Exception {
        when(users.findByEmail(EMAIL)).thenReturn(Optional.of(user));
        String lastingFeedback = "{\"reason\":[\"Color\"],\"persistence\":[\"lasting\"]}";
        when(looks.lasting(USER_ID)).thenReturn(List.of(new Lasting(lastingFeedback, "old-look")));
        when(looks.items(List.of("old-look"))).thenReturn(Map.of("old-look",
            List.of(new ItemRef(0, "top", "13"), new ItemRef(1, "bottom", "139798"))));
        when(catalog.findByIds(any())).thenReturn(topAndBottom());
        when(ai.outfits(any())).thenReturn(json.readTree("""
            [{"id":"13","slot":"top"},{"id":"139798","slot":"bottom"}]
            """));

        service.suggest(EMAIL,
            new SuggestRequest(Map.of("layout", List.of("Top + trousers")), null, null));

        ArgumentCaptor<Map<String, Object>> aiRequest = ArgumentCaptor.forClass(Map.class);
        verify(ai).outfits(aiRequest.capture());
        List<Map<String, Object>> preferences =
            (List<Map<String, Object>>) aiRequest.getValue().get("preferences");
        assertThat(preferences).hasSize(1);
        assertThat(preferences.get(0)).containsEntry("pair", "13-139798");
        assertThat(preferences.get(0).get("feedback")).isEqualTo(json.readTree(lastingFeedback));
        assertThat((List<?>) preferences.get(0).get("items")).hasSize(2);
    }
}
