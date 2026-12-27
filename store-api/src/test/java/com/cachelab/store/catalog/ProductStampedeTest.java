package com.cachelab.store.catalog;

import com.cachelab.store.cache.CacheKeys;
import com.cachelab.store.cache.CacheStats;
import com.cachelab.store.cache.LocalProductCache;
import com.cachelab.store.catalog.dto.ProductResponse;
import com.cachelab.store.catalog.service.ProductService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Lesson 4.2: a small stampede against the real app, cache_lab_test (MySQL) and Redis drawer 15.
 * 20 threads ask for the same product the moment its key is missing. With the lock, MySQL is read once.
 */
@SpringBootTest
@ActiveProfiles("test")
class ProductStampedeTest {

    private static final long PRODUCT_ID = 9L;
    private static final int THREADS = 20;

    @Autowired
    private ProductService productService;

    @Autowired
    private CacheStats cacheStats;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private LocalProductCache localProductCache;

    @AfterEach
    void cleanUp() {
        redisTemplate.delete(List.of(CacheKeys.product(PRODUCT_ID), CacheKeys.productLock(PRODUCT_ID)));
    }

    @Test
    void manySimultaneousMissesLoadMySqlOnlyOnce() throws Exception {
        redisTemplate.delete(CacheKeys.product(PRODUCT_ID));          // the hot key just disappeared
        localProductCache.clear();                                     // and no server-memory copy either
        cacheStats.reset();

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch startGate = new CountDownLatch(1);              // all threads wait here, then go together
        List<Future<ProductResponse>> results = new ArrayList<>();
        try {
            for (int i = 0; i < THREADS; i++) {
                results.add(pool.submit(() -> {
                    startGate.await();
                    return productService.getById(PRODUCT_ID);
                }));
            }
            startGate.countDown();                                     // open the door: the herd runs

            for (Future<ProductResponse> result : results) {
                assertThat(result.get(10, TimeUnit.SECONDS).id()).isEqualTo(PRODUCT_ID);   // everyone got it
            }
        } finally {
            pool.shutdownNow();
        }

        assertThat(cacheStats.snapshot().dbLoads()).isEqualTo(1);     // the whole herd cost MySQL one query
        assertThat(redisTemplate.hasKey(CacheKeys.productLock(PRODUCT_ID))).isFalse();   // lock released
    }
}
