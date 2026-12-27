package com.cachelab.store.cache;

import com.cachelab.store.catalog.dto.ProductResponse;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Optional;

/**
 * Lesson 5.1: a small product cache inside this app server's own memory (Caffeine), in front of Redis.
 *
 * Why: even a Redis hit is a network round trip, and for a hot key every one of those trips goes to the
 * same key (in a Redis cluster, the same shard). A copy in the server's memory answers in microseconds
 * and never leaves the server. Read order: server memory → Redis → MySQL.
 *
 * Every server has its OWN copy. A price update can only evict the copy on the server that handled it;
 * the others keep the old price until it expires. That's why the TTL is only a few seconds.
 */
@Component
public class LocalProductCache {

    /** At most 10,000 products (a few MB). When full, Caffeine drops the least useful entries. */
    static final int MAX_PRODUCTS = 10_000;

    /** A copy lives 5 s after it was written: the most another server can be behind after a price change. */
    static final Duration TTL = Duration.ofSeconds(5);

    /*
     * Cache<Long, ProductResponse>: product id → product. ProductResponse is a record (can't be changed),
     * so handing the same object to many requests at once is safe.
     * Eviction when full is Caffeine's W-TinyLFU: like LRU, but it also looks at how often an entry is used.
     */
    private final Cache<Long, ProductResponse> cache;

    /** Used by Spring: the real clock. */
    public LocalProductCache() {
        this(Ticker.systemTicker());
    }

    /** Used by tests: a fake clock, so a test can jump 5 seconds ahead without sleeping. */
    LocalProductCache(Ticker ticker) {
        this.cache = Caffeine.newBuilder()
                .maximumSize(MAX_PRODUCTS)
                .expireAfterWrite(TTL)
                .ticker(ticker)
                .build();
    }

    public Optional<ProductResponse> get(Long productId) {
        return Optional.ofNullable(cache.getIfPresent(productId));
    }

    public void put(Long productId, ProductResponse product) {
        cache.put(productId, product);
    }

    public void evict(Long productId) {
        cache.invalidate(productId);
    }

    /** Empties this server's copy (tests use it to start from a known state). */
    public void clear() {
        cache.invalidateAll();
    }
}
