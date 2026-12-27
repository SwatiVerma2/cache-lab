package com.cachelab.store.cache;

/**
 * Response DTO for GET /api/v1/admin/cache-stats.
 * dbLoads (lesson 4.2): how many times MySQL was actually read to fill the cache.
 */
public record CacheStatsResponse(long hits, long misses, long lookups, double hitRatioPercent, long dbLoads) {
}
