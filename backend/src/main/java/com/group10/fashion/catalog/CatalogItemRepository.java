package com.group10.fashion.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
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

    public Optional<CatalogItem> findById(long id) {
        List<CatalogItem> rows = jdbc.query(
            "select id, image, category, category_type, attributes, color from catalog_items where id = ?",
            (rs, i) -> new CatalogItem(
                rs.getLong("id"),
                rs.getString("image"),
                rs.getString("category"),
                rs.getString("category_type"),
                toList(rs.getString("attributes")),
                rs.getString("color")),
            id);
        return rows.stream().findFirst();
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
