package com.group10.fashion.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

// Nạp file seed (DeepFashion hoặc all_outfits) vào bảng catalog_items.
// Làm 2 bước: kiểm tra hết file trước, rồi mới ghi. File có một dòng lỗi thì không ghi gì cả.
@Component
public class CatalogLoader {

    // mỗi câu INSERT ghi 500 món, 20.000 món chỉ cần 40 câu
    private static final int CHUNK = 500;

    private static final String ALL_OUTFITS_IMAGES = "all_outfits/items/";

    private static final String UPSERT_HEAD =
        "insert into catalog_items (id, image, category, category_type, attributes, color) values ";
    // có rồi thì cập nhật, chưa có thì thêm; không bao giờ xóa món nào
    private static final String UPSERT_TAIL = """
         as new on duplicate key update
            image = new.image, category = new.category, category_type = new.category_type,
            attributes = new.attributes, color = new.color""";

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;
    private final TransactionTemplate tx;

    public CatalogLoader(JdbcTemplate jdbc, ObjectMapper json, PlatformTransactionManager transactionManager) {
        this.jdbc = jdbc;
        this.json = json;
        this.tx = new TransactionTemplate(transactionManager);
    }

    public record Result(boolean loaded, int itemCount) {}

    // luôn nạp, kể cả khi file giống lần trước
    public int load(Path file) {
        byte[] bytes = read(file);
        return apply(file, bytes, sha256(bytes));
    }

    // chỉ nạp khi file khác lần nạp trước
    public Result loadIfChanged(Path file) {
        byte[] bytes = read(file);
        String hash = sha256(bytes);
        List<Object[]> last = jdbc.query(
            "select source_sha256, item_count from catalog_sync where id = 1",
            (rs, i) -> new Object[] {rs.getString(1), rs.getInt(2)});
        if (!last.isEmpty() && hash.equals(last.get(0)[0])) {
            return new Result(false, (Integer) last.get(0)[1]);
        }
        return new Result(true, apply(file, bytes, hash));
    }

    private int apply(Path file, byte[] bytes, String hash) {
        List<CatalogItem> items = parse(file, bytes);
        // ghi trong một transaction: MySQL lỗi giữa chừng thì quay lại như cũ
        tx.executeWithoutResult(status -> {
            for (int from = 0; from < items.size(); from += CHUNK) {
                upsert(items.subList(from, Math.min(from + CHUNK, items.size())));
            }
            jdbc.update("""
                insert into catalog_sync (id, source_sha256, item_count, loaded_at) values (1, ?, ?, now(6))
                as new on duplicate key update
                    source_sha256 = new.source_sha256, item_count = new.item_count, loaded_at = new.loaded_at""",
                hash, items.size());
        });
        return items.size();
    }

    private void upsert(List<CatalogItem> chunk) {
        StringBuilder sql = new StringBuilder(UPSERT_HEAD);
        List<Object> args = new ArrayList<>(chunk.size() * 6);
        for (int i = 0; i < chunk.size(); i++) {
            sql.append(i == 0 ? "(?, ?, ?, ?, ?, ?)" : ", (?, ?, ?, ?, ?, ?)");
            CatalogItem it = chunk.get(i);
            args.add(it.id());
            args.add(it.image());
            args.add(it.category());
            args.add(it.categoryType());
            args.add(toJson(it.attributes()));
            args.add(it.color());
        }
        sql.append(UPSERT_TAIL);
        jdbc.update(sql.toString(), args.toArray());
    }

    private List<CatalogItem> parse(Path file, byte[] bytes) {
        String[] lines = new String(bytes, StandardCharsets.UTF_8).split("\n", -1);
        List<CatalogItem> items = new ArrayList<>(lines.length);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].strip();
            if (line.isEmpty()) {
                continue;
            }
            int lineNo = i + 1;
            CatalogItem item = parseLine(file, lineNo, line);
            if (!seen.add(item.id())) {
                throw error(file, lineNo, "id " + item.id() + " appears twice");
            }
            items.add(item);
        }
        return items;
    }

    private CatalogItem parseLine(Path file, int lineNo, String line) {
        JsonNode n;
        try {
            n = json.readTree(line);
        } catch (JsonProcessingException e) {
            throw error(file, lineNo, "not valid JSON");
        }
        if (n == null || !n.isObject()) {
            throw error(file, lineNo, "not a JSON object");
        }

        // id ghi dạng số hay chuỗi đều được, miễn là dạng chuẩn và nằm trong 0 … 2^64−1
        JsonNode idNode = n.get("id");
        String idText = idNode == null ? null
            : idNode.isIntegralNumber() ? idNode.bigIntegerValue().toString()
            : idNode.isTextual() ? idNode.asText()
            : null;
        String id = ItemIds.canonical(idText).orElseThrow(() -> error(file, lineNo,
            "id must be a whole number from 0 to 18446744073709551615, without sign or leading zeros"));

        JsonNode attrs = n.get("attributes");
        if (attrs == null || !attrs.isArray()) {
            throw error(file, lineNo, "attributes must be a list of text");
        }
        List<String> attributes = new ArrayList<>(attrs.size());
        for (JsonNode a : attrs) {
            if (!a.isTextual()) {
                throw error(file, lineNo, "attributes must be a list of text");
            }
            attributes.add(a.asText());
        }

        // ảnh all_outfits được phục vụ dưới img/<tên file>, giống giá trị ai-service gửi cho cùng món đó
        String image = text(file, lineNo, n, "image", Integer.MAX_VALUE);
        if (image.startsWith(ALL_OUTFITS_IMAGES)) {
            image = "img/" + image.substring(ALL_OUTFITS_IMAGES.length());
        }
        // giới hạn độ dài khớp với cột trong V3__catalog_items.sql; ảnh kiểm trên giá trị sẽ lưu
        if (image.length() > 255) {
            throw error(file, lineNo, "image is longer than 255 characters");
        }
        return new CatalogItem(
            id,
            image,
            text(file, lineNo, n, "category", 64),
            text(file, lineNo, n, "category_type", 16),
            List.copyOf(attributes),
            text(file, lineNo, n, "color", 32));
    }

    private String text(Path file, int lineNo, JsonNode n, String field, int maxLength) {
        JsonNode v = n.get(field);
        if (v == null || !v.isTextual() || v.asText().isBlank()) {
            throw error(file, lineNo, field + " is missing or empty");
        }
        if (v.asText().length() > maxLength) {
            throw error(file, lineNo, field + " is longer than " + maxLength + " characters");
        }
        return v.asText();
    }

    private CatalogFileException error(Path file, int lineNo, String reason) {
        return new CatalogFileException(file + ", line " + lineNo + ": " + reason);
    }

    private byte[] read(Path file) {
        try {
            return Files.readAllBytes(file);
        } catch (IOException e) {
            throw new CatalogFileException(file + ": cannot be read (" + e.getClass().getSimpleName() + ")");
        }
    }

    private String toJson(List<String> list) {
        try {
            return json.writeValueAsString(list);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            // java nào cũng có SHA-256, không thể xảy ra
            throw new IllegalStateException(e);
        }
    }
}
