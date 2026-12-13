package com.cachelab.store.catalog.controller;

import com.cachelab.store.catalog.dto.ProductResponse;
import com.cachelab.store.catalog.service.ProductService;
import com.cachelab.store.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Product pages. Public on purpose: shoppers browse without logging in.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final ProductService productService;

    @GetMapping("/{productId}")
    public ResponseEntity<ApiResponse<ProductResponse>> getById(@PathVariable("productId") Long productId) {
        log.debug("ProductController::getById::productId={}", productId);
        ProductResponse product = productService.getById(productId);
        return ResponseEntity.ok(new ApiResponse<>(product));
    }
}
