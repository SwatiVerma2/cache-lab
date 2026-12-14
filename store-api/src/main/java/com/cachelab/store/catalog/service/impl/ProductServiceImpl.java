package com.cachelab.store.catalog.service.impl;

import com.cachelab.store.cache.CacheClient;
import com.cachelab.store.cache.CacheKeys;
import com.cachelab.store.catalog.dto.ProductResponse;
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
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProductServiceImpl implements ProductService {

    /** How long a cached product lives. Lesson 1.9 adds jitter (a small random extra). */
    private static final Duration PRODUCT_TTL = Duration.ofMinutes(10);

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
        Optional<ProductResponse> cached = cacheClient.get(key, ProductResponse.class);
        if (cached.isPresent()) {
            log.debug("ProductServiceImpl::getById::cache hit, productId={}", productId);
            return cached.get();
        }

        // 2. Miss: go to the source of truth.
        log.debug("ProductServiceImpl::getById::cache miss, loading from MySQL, productId={}", productId);
        ProductResponse fresh = productRepository.findById(productId)
                .map(ProductResponse::from)
                .orElseThrow(() -> new ProductNotFoundException(productId));

        // 3. Keep a copy for the next reader.
        cacheClient.set(key, fresh, PRODUCT_TTL);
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
