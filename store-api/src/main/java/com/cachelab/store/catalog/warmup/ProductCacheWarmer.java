package com.cachelab.store.catalog.warmup;

import com.cachelab.store.catalog.service.ProductService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.LongStream;

/**
 * Lesson 4.3: pre-warm the product cache once, right after the app has started.
 *
 * Why: after a restart or a Redis flush the cache is empty, so the first wave of visitors all miss and every
 * one of them goes to MySQL (lesson 1.11 "cold" run). Loading the popular products first means those visitors
 * get hits from the very first request.
 *
 * This class only decides WHEN and WHICH products. HOW they are loaded and cached is ProductService#prewarm.
 * Turned off with cache.prewarm.enabled=false (tests do that, so they start from an empty cache).
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "cache.prewarm", name = "enabled", havingValue = "true")
public class ProductCacheWarmer {

    private final ProductService productService;
    private final int productCount;
    private final int batchSize;

    public ProductCacheWarmer(ProductService productService,
                              @Value("${cache.prewarm.product-count}") int productCount,
                              @Value("${cache.prewarm.batch-size}") int batchSize) {
        if (productCount < 0 || batchSize < 1) {
            throw new IllegalArgumentException("cache.prewarm needs product-count >= 0 and batch-size >= 1");
        }
        this.productService = productService;
        this.productCount = productCount;
        this.batchSize = batchSize;
    }

    /*
     * ApplicationReadyEvent: Spring publishes it once the app is fully started (web server included).
     * Popular products in our store = ids 1..productCount (the same ones load/01-product-page.js treats as popular).
     * In a real shop this list would come from bestseller or analytics data.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void warmUp() {
        long start = System.nanoTime();
        int cached = 0;
        try {
            for (long first = 1; first <= productCount; first += batchSize) {
                long last = Math.min(first + batchSize - 1, productCount);
                List<Long> ids = LongStream.rangeClosed(first, last).boxed().toList();
                cached += productService.prewarm(ids);
            }
        } catch (RuntimeException ex) {
            // Pre-warming is a bonus. An exception here would stop the app, so log it and carry on:
            // the products not warmed are simply loaded on their first miss, as before.
            log.warn("ProductCacheWarmer::warmUp::stopped after {} products, the app continues with a partly cold cache: {}",
                    cached, ex.getMessage());
            return;
        }
        long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        log.info("ProductCacheWarmer::warmUp::pre-warmed {} products in {} ms", cached, millis);
    }
}
