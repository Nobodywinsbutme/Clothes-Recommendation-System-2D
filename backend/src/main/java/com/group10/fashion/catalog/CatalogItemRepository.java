package com.group10.fashion.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Đọc bằng JdbcTemplate chứ không dùng JPA: bảng này do Flyway quản lý,
// không cần Hibernate kiểm tra nó lúc khởi động.
@Repository
public class CatalogItemRepository {

    private static final TypeReference<List<String>> STRING_LIST = new TypeReference<>() {};

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    public CatalogItemRepository(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    private static final String COLUMNS = "select id, image, category, category_type, attributes, color from catalog_items";

    // id truyền vào là chuỗi để MySQL so chuỗi với chuỗi và dùng được khóa chính
    public Optional<CatalogItem> findById(String id) {
        return jdbc.query(COLUMNS + " where id = ?", this::map, id).stream().findFirst();
    }

    /** các món tìm thấy, theo id; id không có trong catalog thì không có trong kết quả */
    public Map<String, CatalogItem> findByIds(Collection<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        String marks = String.join(",", Collections.nCopies(ids.size(), "?"));
        Map<String, CatalogItem> found = new HashMap<>();
        jdbc.query(COLUMNS + " where id in (" + marks + ")", this::map, ids.toArray())
            .forEach(item -> found.put(item.id(), item));
        return found;
    }

    private CatalogItem map(ResultSet rs, int row) throws SQLException {
        return new CatalogItem(
            rs.getString("id"),
            rs.getString("image"),
            rs.getString("category"),
            rs.getString("category_type"),
            toList(rs.getString("attributes")),
            rs.getString("color"));
    }

    private List<String> toList(String jsonArray) {
        try {
            return json.readValue(jsonArray, STRING_LIST);
        } catch (JsonProcessingException e) {
            // dữ liệu trong bảng luôn do loader ghi, nên lỗi ở đây là lỗi thật, không được bỏ qua
            throw new IllegalStateException("catalog_items.attributes is not a JSON string array", e);
        }
    }
}
