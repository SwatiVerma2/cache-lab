package com.cachelab.store.catalog.service.impl;

import com.cachelab.store.catalog.dto.ProductResponse;
import com.cachelab.store.catalog.exception.ProductNotFoundException;
import com.cachelab.store.catalog.repository.ProductRepository;
import com.cachelab.store.catalog.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lesson 1.4: every call goes straight to MySQL. No cache yet; this is our "before" picture.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    private final ProductRepository productRepository;

    @Override
    @Transactional(readOnly = true)
    public ProductResponse getById(Long productId) {
        log.debug("ProductServiceImpl::getById::productId={}", productId);
        return productRepository.findById(productId)            // SELECT ... FROM products WHERE id = ?
                .map(ProductResponse::from)                     // entity -> DTO
                .orElseThrow(() -> new ProductNotFoundException(productId));
    }
}
