package com.group10.fashion.studio;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.group10.fashion.catalog.CatalogItem;
import com.group10.fashion.catalog.CatalogItemRepository;
import com.group10.fashion.catalog.ItemIds;
import com.group10.fashion.studio.LookRepository.BoardRow;
import com.group10.fashion.studio.LookRepository.ItemRef;
import com.group10.fashion.studio.LookRepository.Lasting;
import com.group10.fashion.studio.LookRepository.NewLook;
import com.group10.fashion.studio.LookRepository.OwnedLook;
import com.group10.fashion.studio.StudioController.BoardResponse;
import com.group10.fashion.studio.StudioController.LookItemResponse;
import com.group10.fashion.studio.StudioController.LookResponse;
import com.group10.fashion.studio.StudioController.SaveRequest;
import com.group10.fashion.studio.StudioController.SuggestRequest;
import com.group10.fashion.user.User;
import com.group10.fashion.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class StudioService {

    static final String SAVE_FIRST = "Hãy lưu outfit trước khi chia sẻ.";

    // 7 look mẫu cố định của frontend (frontend/lib/outfits.ts), không có trong bảng looks
    private static final Pattern SAMPLE = Pattern.compile("look-[1-7]");

    private final LookRepository looks;
    private final LikeRepository likes;
    private final CatalogItemRepository catalog;
    private final UserRepository users;
    private final AiOutfitClient ai;
    private final TransactionTemplate tx;
    private final ObjectMapper json;

    public StudioService(LookRepository looks, LikeRepository likes, CatalogItemRepository catalog,
                         UserRepository users, AiOutfitClient ai, PlatformTransactionManager txManager,
                         ObjectMapper json) {
        this.looks = looks;
        this.likes = likes;
        this.catalog = catalog;
        this.users = users;
        this.ai = ai;
        this.tx = new TransactionTemplate(txManager);
        this.json = json;
    }


    public LookResponse suggest(String email, SuggestRequest request) {
        User user = currentUser(email);

        // 1. Đọc ngữ cảnh. Sửa một look thì dùng lại câu trả lời gốc của look đó.
        JsonNode answers = json.valueToTree(request.answers());
        JsonNode feedback = request.feedback() == null ? json.createObjectNode() : json.valueToTree(request.feedback());
        List<Map<String, Object>> previous = List.of();
        List<String> priorPairs = List.of();
        String replacesId = null;
        if (request.previousId() != null) {
            OwnedLook old = looks.findOwned(request.previousId().toString(), user.getId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
            replacesId = old.id();
            answers = readJson(old.answers());
            previous = itemsForAi(old.id());
            priorPairs = looks.chainPairs(old.id(), user.getId());
        }

        Map<String, Object> aiRequest = new LinkedHashMap<>();
        aiRequest.put("answers", answers);
        aiRequest.put("feedback", feedback);
        aiRequest.put("previous", previous);
        aiRequest.put("priorPairs", priorPairs);
        aiRequest.put("preferences", preferences(user.getId()));
        aiRequest.put("popularity", likes.popularity());

        // 2. Gọi ai-service, lúc này không giữ transaction nào (có thể chờ tới 60 giây).
        JsonNode answer = ai.outfits(aiRequest);

        // 3. Kết quả từ dịch vụ khác cũng phải kiểm như dữ liệu người dùng gửi lên.
        List<ItemRef> refs = checkOutfit(answer);
        Map<String, CatalogItem> items = catalog.findByIds(refs.stream().map(ItemRef::itemId).toList());
        if (items.size() != refs.size()) {
            throw AiOutfitClient.invalid();
        }

        // 4. Lưu look và các món trong một transaction.
        String id = UUID.randomUUID().toString();
        // DB giữ tới micro giây; cắt trước để thời gian trả về khớp với lúc đọc lại
        Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
        String title = refs.stream().map(r -> items.get(r.itemId()).category()).collect(Collectors.joining(" + "));
        boolean lasting = texts(feedback.get("persistence")).contains("lasting");
        NewLook look = new NewLook(id, user.getId(), title, writeJson(answers), writeJson(feedback),
            replacesId, lasting, now, refs);
        tx.executeWithoutResult(status -> looks.insert(look));

        return new LookResponse(id, title, generatedDescription(refs, items), user.getDisplayName(),
            itemResponses(refs, items), now, true, false, false, 0);
    }

    private static final List<String> EXTRAS = List.of("shoes", "bag", "accessory");

    /** Store garments first, then at most one item per optional slot. */
    private List<ItemRef> checkOutfit(JsonNode answer) {
        Map<String, String> bySlot = new LinkedHashMap<>();
        for (JsonNode node : answer) {
            JsonNode id = node.get("id");
            JsonNode slot = node.get("slot");
            if (id == null || slot == null || !slot.isTextual() || !(id.isTextual() || id.isIntegralNumber())) {
                throw AiOutfitClient.invalid();
            }
            String idText = id.isIntegralNumber() ? id.bigIntegerValue().toString() : id.asText();
            String itemId = ItemIds.canonical(idText).orElseThrow(AiOutfitClient::invalid);
            if (bySlot.put(slot.asText(), itemId) != null) {
                throw AiOutfitClient.invalid(); // hai món cùng một slot
            }
        }
        List<String> slots = new ArrayList<>(bySlot.containsKey("dress")
            ? List.of("dress") : List.of("top", "bottom"));
        EXTRAS.stream().filter(bySlot::containsKey).forEach(slots::add);
        if (bySlot.size() != slots.size() || !bySlot.keySet().containsAll(slots)
            || new HashSet<>(bySlot.values()).size() != bySlot.size()) {
            throw AiOutfitClient.invalid();
        }
        List<ItemRef> refs = new ArrayList<>();
        for (String slot : slots) {
            refs.add(new ItemRef(refs.size(), slot, bySlot.get(slot)));
        }
        return refs;
    }

    /** feedback "lasting" người dùng đã xác nhận: chê bộ nào, cặp nào, vì sao */
    private List<Map<String, Object>> preferences(long ownerId) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Lasting l : looks.lasting(ownerId)) {
            List<Map<String, Object>> items = itemsForAi(l.replacedId());
            Map<String, Object> pref = new LinkedHashMap<>();
            pref.put("items", items);
            pref.put("pair", items.stream().filter(i -> !EXTRAS.contains(i.get("slot")))
                .map(i -> (String) i.get("id")).collect(Collectors.joining("-")));
            pref.put("feedback", readJson(l.feedback()));
            out.add(pref);
        }
        return out;
    }

    /** các món của một look, đúng dạng ai-service dùng cho "previous" */
    private List<Map<String, Object>> itemsForAi(String lookId) {
        List<ItemRef> refs = looks.items(List.of(lookId)).getOrDefault(lookId, List.of());
        Map<String, CatalogItem> items = catalog.findByIds(refs.stream().map(ItemRef::itemId).toList());
        List<Map<String, Object>> out = new ArrayList<>();
        for (LookItemResponse i : itemResponses(refs, items)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", i.id());
            m.put("slot", i.slot());
            m.put("category", i.category());
            m.put("color", i.color());
            m.put("image", i.image());
            m.put("attributes", i.attributes());
            out.add(m);
        }
        return out;
    }


    public void save(String email, String lookId, SaveRequest request) {
        User user = currentUser(email);
        // mô tả để trống = dùng câu tự ghép từ các món
        String description = request.description() == null || request.description().isEmpty()
            ? null : request.description();
        int changed = looks.save(lookId, user.getId(), request.title(), description, now());
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    public void share(String email, String lookId) {
        User user = currentUser(email);
        if (looks.share(lookId, user.getId(), now()) == 0) {
            // look của chính mình nhưng chưa lưu thì nói rõ; look của người khác thì như không tồn tại
            if (looks.owns(lookId, user.getId())) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, SAVE_FIRST);
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /** tim hoặc bỏ tim; được tim look của mình, look đã chia sẻ và 7 look mẫu */
    public void love(String email, String lookId, boolean liked) {
        User user = currentUser(email);
        if (SAMPLE.matcher(lookId).matches()) {
            if (liked) {
                likes.loveSample(user.getId(), lookId, now());
            } else {
                likes.unloveSample(user.getId(), lookId);
            }
            return;
        }
        requireVisible(lookId, user);
        if (liked) {
            likes.loveLook(user.getId(), lookId, now());
        } else {
            likes.unloveLook(user.getId(), lookId);
        }
    }

    /** ghi một lần việc người này đã thấy look; dùng cho độ phổ biến */
    public void impression(String email, String lookId) {
        User user = currentUser(email);
        requireVisible(lookId, user);
        likes.impression(user.getId(), lookId, now());
    }

    // look của người khác chưa chia sẻ thì trả lời như không tồn tại
    private void requireVisible(String lookId, User user) {
        if (!looks.visibleTo(lookId, user.getId())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }


    public BoardResponse board(String email) {
        Long viewerId = email == null ? null : users.findByEmail(email).map(User::getId).orElse(null);
        List<BoardRow> rows = looks.board(viewerId);
        Map<String, List<ItemRef>> refsByLook = looks.items(rows.stream().map(BoardRow::id).toList());
        Map<String, CatalogItem> items = catalog.findByIds(refsByLook.values().stream()
            .flatMap(List::stream).map(ItemRef::itemId).collect(Collectors.toSet()));

        List<LookResponse> out = new ArrayList<>();
        for (BoardRow row : rows) {
            List<ItemRef> refs = refsByLook.getOrDefault(row.id(), List.of());
            String description = row.description() != null ? row.description() : generatedDescription(refs, items);
            out.add(new LookResponse(row.id(), row.title(), description, row.author(), itemResponses(refs, items),
                row.createdAt(), viewerId != null && viewerId == row.ownerId(), row.saved(), row.shared(), row.likes()));
        }
        List<String> liked = viewerId == null ? List.of() : likes.liked(viewerId);
        return new BoardResponse(out, liked, likes.sampleCounts());
    }


    private User currentUser(String email) {
        // token hợp lệ nhưng user đã bị xóa: coi như chưa đăng nhập
        return users.findByEmail(email).orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    private static Instant now() {
        return Instant.now().truncatedTo(ChronoUnit.MICROS);
    }

    /** ví dụ "pink Blouse + blue Jeans" */
    private static String generatedDescription(List<ItemRef> refs, Map<String, CatalogItem> items) {
        return refs.stream()
            .map(r -> items.get(r.itemId()))
            .map(i -> i.color() + " " + i.category())
            .collect(Collectors.joining(" + "));
    }

    private static List<LookItemResponse> itemResponses(List<ItemRef> refs, Map<String, CatalogItem> items) {
        return refs.stream().map(r -> {
            CatalogItem i = items.get(r.itemId());
            return new LookItemResponse(i.id(), r.slot(), i.category(), i.color(), i.image(),
                i.attributes());
        }).toList();
    }

    private static List<String> texts(JsonNode array) {
        List<String> out = new ArrayList<>();
        if (array != null && array.isArray()) {
            array.forEach(n -> out.add(n.asText()));
        }
        return out;
    }

    private JsonNode readJson(String text) {
        try {
            return json.readTree(text);
        } catch (JsonProcessingException e) {
            // cột json do chính backend ghi; đọc lỗi nghĩa là dữ liệu hỏng thật
            throw new IllegalStateException("stored look json is not valid", e);
        }
    }

    private String writeJson(JsonNode node) {
        try {
            return json.writeValueAsString(node);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
