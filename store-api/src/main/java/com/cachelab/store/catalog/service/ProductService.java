package com.cachelab.store.catalog.service;

import com.cachelab.store.catalog.dto.ProductPageResponse;
import com.cachelab.store.catalog.dto.ProductResponse;

import java.math.BigDecimal;

public interface ProductService {

    ProductResponse getById(Long productId);

    ProductResponse updatePrice(Long productId, BigDecimal newPrice);

    ProductPageResponse listByCategory(String category, int page, int size);
}
