package com.cachelab.store.catalog.dto;

import java.util.List;

/**
 * What GET /api/v1/products?category=... returns: one page of a category, in id order.
 */
public record ProductPageResponse(
        String category,
        int page,
        int size,
        List<ProductResponse> items) {

    public ProductPageResponse {
        items = List.copyOf(items);                    // unmodifiable copy
    }
}
