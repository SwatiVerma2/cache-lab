package com.cachelab.store.cache;

import java.time.Duration;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Lesson 1.9: TTL with jitter.
 * Keys cached at the same moment (after a restart, a deploy or a traffic spike) would otherwise all expire
 * at the same second, and all their misses would hit MySQL together. A small random extra spreads them out.
 */
public final class CacheTtl {

    private CacheTtl() {
        throw new UnsupportedOperationException("Utility class");
    }

    /** base + a random extra between 0 and maxJitter (whole seconds), e.g. 10 min + 0..120 s. */
    public static Duration withJitter(Duration base, Duration maxJitter) {
        long extraSeconds = ThreadLocalRandom.current().nextLong(maxJitter.toSeconds() + 1);
        return base.plusSeconds(extraSeconds);
    }
}
