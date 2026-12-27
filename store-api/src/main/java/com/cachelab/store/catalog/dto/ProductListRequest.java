package com.cachelab.store.catalog.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/**
 * Query parameters of GET /api/v1/products?category=phones&page=0&size=20.
 * page and size are optional: page defaults to 0 (the first page), size to 20.
 */
public record ProductListRequest(
        @NotBlank(message = "Category is required")
        String category,

        @Min(value = 0, message = "Page must be 0 or more")
        Integer page,

        @Min(value = 1, message = "Size must be at least 1")
        @Max(value = ProductListRequest.MAX_PAGE_SIZE, message = "Size can be at most 50")
        Integer size) {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_PAGE_SIZE = 20;
    public static final int MAX_PAGE_SIZE = 50;

    public int pageOrDefault() {
        return page == null ? DEFAULT_PAGE : page;
    }

    public int sizeOrDefault() {
        return size == null ? DEFAULT_PAGE_SIZE : size;
    }
}
