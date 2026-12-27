package com.cachelab.store.cache;

/**
 * Response DTO for GET /api/v1/admin/cache-stats.
 * localHits (lesson 5.1): answered from this server's own memory; hits / misses: Redis lookups.
 * lookups = localHits + hits + misses; hitRatioPercent = (localHits + hits) / lookups.
 * dbLoads (lesson 4.2): how many times MySQL was actually read to fill the cache.
 */
public record CacheStatsResponse(long localHits, long hits, long misses, long lookups,
                                 double hitRatioPercent, long dbLoads) {
}
