package com.cachelab.store.catalog.service.impl;

import com.cachelab.store.cache.CacheClient;
import com.cachelab.store.cache.CacheKeys;
import com.cachelab.store.cache.CacheLookup;
import com.cachelab.store.cache.CacheTtl;
import com.cachelab.store.catalog.dto.ProductResponse;
import com.cachelab.store.catalog.entity.Product;
import com.cachelab.store.catalog.exception.ProductNotFoundException;
import com.cachelab.store.catalog.repository.ProductRepository;
import com.cachelab.store.catalog.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Optional;

/**
 * Cache-aside.
 * Read (lesson 1.7): ask Redis first; only on a miss read MySQL and keep a copy in Redis.
 * Update (lesson 1.8): write MySQL, then delete the copy in Redis.
 * Lesson 1.9: TTL jitter, and a short-lived "not found" marker for products that don't exist.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    /** A cached product lives 10 minutes plus a random 0–2 minutes (jitter, lesson 1.9). */
    private static final Duration PRODUCT_TTL = Duration.ofMinutes(10);
    private static final Duration PRODUCT_TTL_JITTER = Duration.ofMinutes(2);

    /** "This product doesn't exist" is remembered only briefly, so a product added later shows up quickly. */
    private static final Duration NOT_FOUND_TTL = Duration.ofSeconds(60);

    private final ProductRepository productRepository;
    private final CacheClient cacheClient;
    private final TransactionTemplate transactionTemplate;

    /*
     * No @Transactional here on purpose.
     * A transaction would borrow a MySQL connection (and send the transaction housekeeping statements)
     * BEFORE we even look in Redis, so every cache hit would still cost MySQL work.
     * On a miss, findById runs in its own short read-only transaction provided by Spring Data.
     */
    @Override
    public ProductResponse getById(Long productId) {
        String key = CacheKeys.product(productId);

        // 1. Ask Redis first.
        CacheLookup<ProductResponse> cached = cacheClient.get(key, ProductResponse.class);
        if (cached.isHit()) {
            log.debug("ProductServiceImpl::getById::cache hit, productId={}", productId);
            return cached.value();
        }
        if (cached.isNotFound()) {
            // Redis remembers that MySQL has no such product: answer 404 without asking MySQL again.
            log.debug("ProductServiceImpl::getById::cached not-found marker, productId={}", productId);
            throw new ProductNotFoundException(productId);
        }

        // 2. Miss: go to the source of truth.
        log.debug("ProductServiceImpl::getById::cache miss, loading from MySQL, productId={}", productId);
        Optional<Product> row = productRepository.findById(productId);
        if (row.isEmpty()) {
            // 3a. Remember "doesn't exist" for a short time: stops cache penetration.
            cacheClient.setNotFound(key, NOT_FOUND_TTL);
            throw new ProductNotFoundException(productId);
        }

        // 3b. Keep a copy for the next reader. Each key gets a slightly different lifetime (jitter).
        ProductResponse fresh = ProductResponse.from(row.get());
        cacheClient.set(key, fresh, CacheTtl.withJitter(PRODUCT_TTL, PRODUCT_TTL_JITTER));
        return fresh;
    }

    /*
     * Lesson 1.8: the cache-aside update. Write the truth first, then DELETE the copy (don't overwrite it).
     * transactionTemplate.execute(...) is the whole transaction: it commits when the block returns.
     * The Redis delete is outside it on purpose: it runs only after MySQL has committed the new price,
     * and Redis is never called while a MySQL connection is held.
     */
    @Override
    public ProductResponse updatePrice(Long productId, BigDecimal newPrice) {
        // 1. Write the truth (MySQL), inside a short transaction.
        ProductResponse updated = transactionTemplate.execute(status -> {
            int matchedRows = productRepository.updatePrice(productId, newPrice);
            if (matchedRows == 0) {
                throw new ProductNotFoundException(productId);        // rolls back; nothing to delete
            }
            return productRepository.findById(productId)
                    .map(ProductResponse::from)
                    .orElseThrow(() -> new ProductNotFoundException(productId));
        });

        // 2. MySQL has committed. Remove the old copy so the next reader loads the new price.
        cacheClient.delete(CacheKeys.product(productId));
        log.info("ProductServiceImpl::updatePrice::price updated, cache key deleted, productId={}", productId);
        return updated;
    }
}
