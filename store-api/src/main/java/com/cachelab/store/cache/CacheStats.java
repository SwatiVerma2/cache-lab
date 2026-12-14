package com.cachelab.store.cache;

import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.LongAdder;

/**
 * Counts cache hits and misses for this app instance (in memory, starts at 0 on every restart).
 *
 * LongAdder instead of a plain long: 50 threads add to these counters at the same time.
 * A plain long++ would lose updates; LongAdder is built for many threads incrementing at once.
 */
@Component
public class CacheStats {

    private static final double PERCENT = 100.0;

    private final LongAdder hits = new LongAdder();
    private final LongAdder misses = new LongAdder();

    public void recordHit() {
        hits.increment();
    }

    public void recordMiss() {
        misses.increment();
    }

    public CacheStatsResponse snapshot() {
        long hitCount = hits.sum();
        long missCount = misses.sum();
        long lookups = hitCount + missCount;
        double ratio = lookups == 0 ? 0 : Math.round(hitCount * PERCENT * 10 / lookups) / 10.0;   // one decimal
        return new CacheStatsResponse(hitCount, missCount, lookups, ratio);
    }

    public void reset() {
        hits.reset();
        misses.reset();
    }
}
