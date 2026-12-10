package com.group10.fashion.catalog;

import java.util.List;

public record CatalogItem(
    long id,
    String image,
    String category,
    String categoryType,
    List<String> attributes,
    String color
) {}
