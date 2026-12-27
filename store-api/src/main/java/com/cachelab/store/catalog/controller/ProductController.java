package com.cachelab.store.catalog.controller;

import com.cachelab.store.catalog.dto.ProductListRequest;
import com.cachelab.store.catalog.dto.ProductPageResponse;
import com.cachelab.store.catalog.dto.ProductResponse;
import com.cachelab.store.catalog.dto.UpdatePriceRequest;
import com.cachelab.store.catalog.service.ProductService;
import com.cachelab.store.common.ApiResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Products. Reading is public on purpose: shoppers browse without logging in.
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

    /*
     * Lesson 2.1: one page of a category, e.g. GET /api/v1/products?category=phones&page=0&size=20.
     * Public like the product page. The query parameters are bound into ProductListRequest and validated.
     */
    @GetMapping
    public ResponseEntity<ApiResponse<ProductPageResponse>> listByCategory(@Valid ProductListRequest request) {
        log.debug("ProductController::listByCategory::category={}, page={}, size={}",
                request.category(), request.page(), request.size());
        ProductPageResponse page = productService.listByCategory(
                request.category(), request.pageOrDefault(), request.sizeOrDefault());
        return ResponseEntity.ok(new ApiResponse<>(page));
    }

    /*
     * Lesson 1.8: an admin changes a price.
     * Unprotected only because this is a local learning project; a real service would verify an admin token first.
     */
    @PutMapping("/{productId}/price")
    public ResponseEntity<ApiResponse<ProductResponse>> updatePrice(@PathVariable("productId") Long productId,
                                                                    @RequestBody @Valid UpdatePriceRequest request) {
        log.info("ProductController::updatePrice::productId={}", productId);
        ProductResponse updated = productService.updatePrice(productId, request.price());

        ApiResponse<ProductResponse> response = new ApiResponse<>(updated);
        response.setResponseCodeAndMessage(HttpStatus.OK.value(), "Price updated");
        return ResponseEntity.ok(response);
    }
}
