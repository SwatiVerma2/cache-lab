package com.cachelab.store.cache;

import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.LongAdder;

/**
 * Counts cache hits and misses for this app instance (in memory, starts at 0 on every restart).
 * localHits (lesson 5.1): answered from this server's own memory, Redis not asked.
 * hits / misses: Redis lookups. The hit ratio counts both levels: any cache that answered is a hit.
 *
 * LongAdder instead of a plain long: 50 threads add to these counters at the same time.
 * A plain long++ would lose updates; LongAdder is built for many threads incrementing at once.
 */
@Component
public class CacheStats {

    private static final double PERCENT = 100.0;

    private final LongAdder localHits = new LongAdder();
    private final LongAdder hits = new LongAdder();
    private final LongAdder misses = new LongAdder();

    /*
     * Lesson 4.2: misses alone can't show the lock working. With the lock, many requests still MISS at the same
     * moment, but only one of them reads MySQL; the rest wait and get the cached copy. So we count MySQL reads too.
     */
    private final LongAdder dbLoads = new LongAdder();

    /** Lesson 5.1: answered from this server's memory (Caffeine). */
    public void recordLocalHit() {
        localHits.increment();
    }

    public void recordHit() {
        hits.increment();
    }

    public void recordMiss() {
        misses.increment();
    }

    /** One query to MySQL to fill the cache (one product, or one batch for a category page). */
    public void recordDbLoad() {
        dbLoads.increment();
    }

    public CacheStatsResponse snapshot() {
        long localHitCount = localHits.sum();
        long hitCount = hits.sum();
        long missCount = misses.sum();
        long lookups = localHitCount + hitCount + missCount;
        long answeredByACache = localHitCount + hitCount;
        double ratio = lookups == 0 ? 0 : Math.round(answeredByACache * PERCENT * 10 / lookups) / 10.0;   // one decimal
        return new CacheStatsResponse(localHitCount, hitCount, missCount, lookups, ratio, dbLoads.sum());
    }

    public void reset() {
        localHits.reset();
        hits.reset();
        misses.reset();
        dbLoads.reset();
    }
}
