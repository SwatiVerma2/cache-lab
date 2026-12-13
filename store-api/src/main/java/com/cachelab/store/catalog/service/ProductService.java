package com.cachelab.store.catalog.service;

import com.cachelab.store.catalog.dto.ProductResponse;

public interface ProductService {

    ProductResponse getById(Long productId);
}
