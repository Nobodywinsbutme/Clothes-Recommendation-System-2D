package com.group10.fashion.catalog;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/catalog/items")
public class CatalogController {

    private final CatalogItemRepository items;

    public CatalogController(CatalogItemRepository items) {
        this.items = items;
    }

    // id nhận dạng chuỗi: "abc" hay số quá lớn cũng chỉ là "không tìm thấy", không phải lỗi 400
    @GetMapping("/{id}")
    public CatalogItemResponse item(@PathVariable String id) {
        long n;
        try {
            n = Long.parseUnsignedLong(id);
        } catch (NumberFormatException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return items.findById(n)
            .map(CatalogItemResponse::from)
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // id trả về dạng chuỗi, giống ai-service và frontend đang dùng
    public record CatalogItemResponse(
        String id, String image, String category, String categoryType, List<String> attributes, String color) {

        static CatalogItemResponse from(CatalogItem it) {
            return new CatalogItemResponse(Long.toUnsignedString(it.id()), it.image(), it.category(),
                it.categoryType(), it.attributes(), it.color());
        }
    }
}
