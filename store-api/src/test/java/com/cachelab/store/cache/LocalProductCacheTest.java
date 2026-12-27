package com.cachelab.store.cache;

import com.cachelab.store.catalog.dto.ProductResponse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit test (no Spring): put/get, evict, and expiry after 5 s using a fake clock instead of sleeping. */
class LocalProductCacheTest {

    private final AtomicLong fakeNanos = new AtomicLong();                   // our clock; we move it by hand
    private final LocalProductCache cache = new LocalProductCache(fakeNanos::get);

    @Test
    void returnsWhatWasPut() {
        cache.put(42L, product(42));

        assertThat(cache.get(42L)).contains(product(42));
        assertThat(cache.get(43L)).isEmpty();
    }

    @Test
    void evictRemovesOnlyThatProduct() {
        cache.put(42L, product(42));
        cache.put(43L, product(43));

        cache.evict(42L);

        assertThat(cache.get(42L)).isEmpty();
        assertThat(cache.get(43L)).isPresent();
    }

    @Test
    void copyExpiresFiveSecondsAfterItWasWritten() {
        cache.put(42L, product(42));

        fakeNanos.addAndGet(Duration.ofMillis(4_999).toNanos());
        assertThat(cache.get(42L)).isPresent();                              // still fresh at 4.999 s

        fakeNanos.addAndGet(Duration.ofMillis(1).toNanos());
        assertThat(cache.get(42L)).isEmpty();                                // gone at 5 s
    }

    @Test
    void clearEmptiesEverything() {
        cache.put(42L, product(42));

        cache.clear();

        assertThat(cache.get(42L)).isEmpty();
    }

    private static ProductResponse product(long id) {
        return new ProductResponse(id, "Phone #" + id, "phones", new BigDecimal("999.00"), 10, "In memory");
    }
}
