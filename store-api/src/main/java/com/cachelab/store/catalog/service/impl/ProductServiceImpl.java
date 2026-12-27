package com.cachelab.store.catalog.service.impl;

import com.cachelab.store.cache.CacheClient;
import com.cachelab.store.cache.CacheKeys;
import com.cachelab.store.cache.CacheLookup;
import com.cachelab.store.cache.CacheStats;
import com.cachelab.store.cache.CacheTtl;
import com.cachelab.store.cache.LocalProductCache;
import com.cachelab.store.catalog.dto.ProductPageResponse;
import com.cachelab.store.catalog.dto.ProductResponse;
import com.cachelab.store.catalog.entity.Product;
import com.cachelab.store.catalog.exception.ProductNotFoundException;
import com.cachelab.store.catalog.repository.ProductRepository;
import com.cachelab.store.catalog.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Cache-aside.
 * Read (lesson 1.7): ask Redis first; only on a miss read MySQL and keep a copy in Redis.
 * Update (lesson 1.8): write MySQL, then delete the copy in Redis.
 * Lesson 1.9: TTL jitter, and a short-lived "not found" marker for products that don't exist.
 * Lesson 2.1: category pages with MGET (many products, one Redis round trip).
 * Lesson 4.2: a Redis lock on a miss, so a stampede on one hot product reaches MySQL only once.
 * Lesson 4.3: pre-warm, filling Redis with products before anyone asks for them.
 * Lesson 5.1: a small cache in this server's own memory in front of Redis (hot keys).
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

    /** Lesson 4.2: the loading lock frees itself after 5 s, in case its holder crashes. */
    private static final Duration LOAD_LOCK_TTL = Duration.ofSeconds(5);

    /** Requests that didn't get the lock wait 20 ms, then look in Redis again… */
    private static final Duration LOCK_WAIT = Duration.ofMillis(20);

    /** …at most 25 times (about half a second), then load from MySQL themselves. */
    private static final int LOCK_MAX_WAITS = 25;

    private final ProductRepository productRepository;
    private final CacheClient cacheClient;
    private final LocalProductCache localProductCache;
    private final CacheStats cacheStats;
    private final TransactionTemplate transactionTemplate;

    /*
     * No @Transactional here on purpose.
     * A transaction would borrow a MySQL connection (and send the transaction housekeeping statements)
     * BEFORE we even look in Redis, so every cache hit would still cost MySQL work.
     * On a miss, findById runs in its own short read-only transaction provided by Spring Data.
     */
    @Override
    public ProductResponse getById(Long productId) {
        // 0. Lesson 5.1: this server's own memory first. No network call at all.
        Optional<ProductResponse> local = localProductCache.get(productId);
        if (local.isPresent()) {
            cacheStats.recordLocalHit();
            return local.get();
        }

        String key = CacheKeys.product(productId);

        // 1. Then Redis.
        CacheLookup<ProductResponse> cached = cacheClient.get(key, ProductResponse.class);
        if (cached.isHit()) {
            log.debug("ProductServiceImpl::getById::cache hit, productId={}", productId);
            localProductCache.put(productId, cached.value());      // the next request on this server skips Redis
            return cached.value();
        }
        if (cached.isNotFound()) {
            // Redis remembers that MySQL has no such product: answer 404 without asking MySQL again.
            log.debug("ProductServiceImpl::getById::cached not-found marker, productId={}", productId);
            throw new ProductNotFoundException(productId);
        }

        // 2. Miss: only ONE request per product may load it from MySQL (lesson 4.2).
        //    "Not found" throws above or inside loadOnce, so only real products reach server memory.
        ProductResponse loaded = loadOnce(productId, key);
        localProductCache.put(productId, loaded);
        return loaded;
    }

    /*
     * Lesson 4.2: stampede protection with a Redis lock (mutex).
     * Many requests can miss the same hot key at the same moment: its TTL ran out, or a price update deleted it.
     * The request that gets the lock loads MySQL and fills the cache. The others wait a moment and look in
     * the cache again, where the winner's copy now is. Thousands of misses, one MySQL query.
     */
    private ProductResponse loadOnce(Long productId, String key) {
        String lockKey = CacheKeys.productLock(productId);
        String token = UUID.randomUUID().toString();          // proves which request owns the lock

        for (int attempt = 0; attempt < LOCK_MAX_WAITS; attempt++) {
            if (cacheClient.tryLock(lockKey, token, LOAD_LOCK_TTL)) {
                try {
                    // Double check: the previous lock holder may have filled the cache just before we got the lock.
                    Optional<ProductResponse> filled = fromCache(cacheClient.recheck(key, ProductResponse.class), productId);
                    return filled.orElseGet(() -> loadFromMySqlAndCache(productId, key));
                } finally {
                    cacheClient.unlock(lockKey, token);       // always release, even if the product wasn't found
                }
            }
            // Someone else is loading it. Wait a moment, then look in Redis again.
            if (!pause(LOCK_WAIT)) {
                break;                                        // interrupted: stop waiting
            }
            Optional<ProductResponse> filled = fromCache(cacheClient.recheck(key, ProductResponse.class), productId);
            if (filled.isPresent()) {
                return filled.get();
            }
        }

        // Waited long enough (very slow MySQL, or the lock holder died). Never fail the page: load it ourselves.
        log.warn("ProductServiceImpl::loadOnce::gave up waiting for the lock, loading from MySQL, productId={}", productId);
        return loadFromMySqlAndCache(productId, key);
    }

    /** HIT → the product; NOT_FOUND → 404 (the winner found no such product); MISS → empty. */
    private Optional<ProductResponse> fromCache(CacheLookup<ProductResponse> lookup, Long productId) {
        if (lookup.isNotFound()) {
            throw new ProductNotFoundException(productId);
        }
        return lookup.isHit() ? Optional.of(lookup.value()) : Optional.empty();
    }

    /** The cache-aside miss path from lessons 1.7 and 1.9: read the truth, then keep a copy. */
    private ProductResponse loadFromMySqlAndCache(Long productId, String key) {
        log.debug("ProductServiceImpl::getById::cache miss, loading from MySQL, productId={}", productId);
        cacheStats.recordDbLoad();
        Optional<Product> row = productRepository.findById(productId);
        if (row.isEmpty()) {
            // Remember "doesn't exist" for a short time: stops cache penetration.
            cacheClient.setNotFound(key, NOT_FOUND_TTL);
            throw new ProductNotFoundException(productId);
        }

        // Keep a copy for the next reader. Each key gets a slightly different lifetime (jitter).
        ProductResponse fresh = ProductResponse.from(row.get());
        cacheClient.set(key, fresh, CacheTtl.withJitter(PRODUCT_TTL, PRODUCT_TTL_JITTER));
        return fresh;
    }

    /** Sleeps; returns false if the thread was interrupted (and keeps the interrupt flag set). */
    private static boolean pause(Duration duration) {
        try {
            Thread.sleep(duration.toMillis());
            return true;
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return false;
        }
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
        // Lesson 5.1: and this server's own copy. Other servers can't see this: they keep the old price
        // until their copy expires (at most 5 s). That's the eventual-consistency price of a local cache.
        localProductCache.evict(productId);
        log.info("ProductServiceImpl::updatePrice::price updated, cache key deleted, productId={}", productId);
        return updated;
    }

    /*
     * Lesson 2.1: a category page. Same cache-aside idea as getById, but for many products at once:
     * one MGET for all of them, one MySQL query for the misses, one pipelined round trip to cache those.
     * The cached product keys are shared with the product page, so a price update (lesson 1.8) shows here too.
     */
    @Override
    public ProductPageResponse listByCategory(String category, int page, int size) {
        // 1. Which products are on this page? Only their ids, from the category index (cheap).
        List<Long> ids = productRepository.findIdsByCategory(category, PageRequest.of(page, size));
        if (ids.isEmpty()) {
            return new ProductPageResponse(category, page, size, List.of());
        }

        // 2. ONE round trip to Redis for all of them: MGET.
        List<String> keys = ids.stream().map(CacheKeys::product).toList();
        List<CacheLookup<ProductResponse>> cached = cacheClient.getAll(keys, ProductResponse.class);

        Map<Long, ProductResponse> byId = new HashMap<>();
        List<Long> missingIds = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            if (cached.get(i).isHit()) {
                byId.put(ids.get(i), cached.get(i).value());
            } else {
                missingIds.add(ids.get(i));   // a miss, or an old "not found" marker: MySQL says it exists now
            }
        }

        // 3. Misses: ONE MySQL query for all of them, then cache them in ONE pipelined round trip.
        if (!missingIds.isEmpty()) {
            byId.putAll(loadAndCache(missingIds));
        }
        log.debug("ProductServiceImpl::listByCategory::category={}, page={}, fromRedis={}, fromMySql={}",
                category, page, ids.size() - missingIds.size(), missingIds.size());

        // 4. Keep MySQL's order. A product deleted in the meantime is simply skipped.
        List<ProductResponse> items = ids.stream().map(byId::get).filter(Objects::nonNull).toList();
        return new ProductPageResponse(category, page, size, items);
    }

    /*
     * Lesson 4.3: pre-warm. Put products into Redis BEFORE anyone asks, so the first visitors after a restart
     * or a Redis flush get hits instead of a burst of misses.
     * Same path as a category page's misses: one SELECT ... IN, one pipelined round trip to Redis, and a
     * jittered TTL per key, so the warmed keys don't all expire together 10 minutes later.
     * A copy already in Redis is simply overwritten with the fresh MySQL value. Ids with no product are skipped.
     */
    @Override
    public int prewarm(List<Long> productIds) {
        if (productIds.isEmpty()) {
            return 0;
        }
        return loadAndCache(productIds).size();
    }

    /** SELECT ... WHERE id IN (...) for the missing products, then store them all in Redis. */
    private Map<Long, ProductResponse> loadAndCache(List<Long> missingIds) {
        Map<Long, ProductResponse> loaded = new HashMap<>();
        Map<String, ProductResponse> toCache = new LinkedHashMap<>();
        cacheStats.recordDbLoad();                                     // one query for the whole batch
        for (Product row : productRepository.findAllById(missingIds)) {
            ProductResponse fresh = ProductResponse.from(row);
            loaded.put(fresh.id(), fresh);
            toCache.put(CacheKeys.product(fresh.id()), fresh);
        }
        cacheClient.setAll(toCache, () -> CacheTtl.withJitter(PRODUCT_TTL, PRODUCT_TTL_JITTER));
        return loaded;
    }
}
