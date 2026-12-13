package com.cachelab.store.catalog.dto;

import com.cachelab.store.catalog.entity.Product;

import java.math.BigDecimal;

/**
 * What GET /api/v1/products/{id} returns. From lesson 1.7 this is also what we store in Redis as JSON.
 */
public record ProductResponse(
        Long id,
        String name,
        String category,
        BigDecimal price,
        Integer stock,
        String description) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(
                product.getId(),
                product.getName(),
                product.getCategory(),
                product.getPrice(),
                product.getStock(),
                product.getDescription());
    }
}
