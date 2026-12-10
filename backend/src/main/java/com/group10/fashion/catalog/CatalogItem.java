package com.group10.fashion.catalog;

import java.util.List;

// id dạng chuỗi chữ số chuẩn (xem ItemIds), vì id Qdrant có thể vượt kiểu long
public record CatalogItem(
    String id,
    String image,
    String category,
    String categoryType,
    List<String> attributes,
    String color
) {}
