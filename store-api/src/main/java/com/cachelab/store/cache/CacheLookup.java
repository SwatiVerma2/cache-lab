package com.cachelab.store.cache;

/**
 * Lesson 1.9: the three possible answers from the cache.
 * HIT       = Redis has the value.
 * NOT_FOUND = Redis remembers that MySQL has no such row (the "not found" marker), so don't ask MySQL.
 * MISS      = Redis knows nothing (or is unavailable), so ask MySQL.
 */
public record CacheLookup<T>(Result result, T value) {

    public enum Result { HIT, NOT_FOUND, MISS }

    public static <T> CacheLookup<T> hit(T value) {
        return new CacheLookup<>(Result.HIT, value);
    }

    public static <T> CacheLookup<T> notFound() {
        return new CacheLookup<>(Result.NOT_FOUND, null);
    }

    public static <T> CacheLookup<T> miss() {
        return new CacheLookup<>(Result.MISS, null);
    }

    public boolean isHit() {
        return result == Result.HIT;
    }

    public boolean isNotFound() {
        return result == Result.NOT_FOUND;
    }

    public boolean isMiss() {
        return result == Result.MISS;
    }
}
