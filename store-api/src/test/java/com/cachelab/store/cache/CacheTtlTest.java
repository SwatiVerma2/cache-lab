package com.cachelab.store.cache;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Plain unit test: no Spring, no Redis.
 */
class CacheTtlTest {

    private static final Duration BASE = Duration.ofMinutes(10);
    private static final Duration MAX_JITTER = Duration.ofMinutes(2);

    @Test
    void ttlStaysBetweenBaseAndBasePlusJitter() {
        for (int i = 0; i < 1_000; i++) {
            long seconds = CacheTtl.withJitter(BASE, MAX_JITTER).toSeconds();
            assertThat(seconds).isBetween(600L, 720L);
        }
    }

    @Test
    void ttlsAreSpreadOutNotAllTheSame() {
        Set<Long> distinct = new HashSet<>();
        for (int i = 0; i < 1_000; i++) {
            distinct.add(CacheTtl.withJitter(BASE, MAX_JITTER).toSeconds());
        }
        // 121 possible values (600..720); 1,000 draws should land on most of them.
        assertThat(distinct.size()).isGreaterThan(50);
    }
}
