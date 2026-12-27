package com.cachelab.store.catalog.service;

import com.cachelab.store.catalog.dto.ProductPageResponse;
import com.cachelab.store.catalog.dto.ProductResponse;

import java.math.BigDecimal;
import java.util.List;

public interface ProductService {

    ProductResponse getById(Long productId);

    ProductResponse updatePrice(Long productId, BigDecimal newPrice);

    ProductPageResponse listByCategory(String category, int page, int size);

    /** Lesson 4.3: loads these products from MySQL into Redis ahead of traffic; returns how many were found. */
    int prewarm(List<Long> productIds);
}
