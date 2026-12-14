package com.cachelab.store.cache;

/**
 * Response DTO for GET /api/v1/admin/cache-stats.
 */
public record CacheStatsResponse(long hits, long misses, long lookups, double hitRatioPercent) {
}
