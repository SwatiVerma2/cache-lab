package com.cachelab.store.cache;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.StringRedisConnection;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The single "reception desk" for Redis. Stores Java objects as JSON text.
 *
 * Golden rule: a cache must never break the page. If Redis is down or a value can't be read,
 * we log a warning and behave like a cache miss, so the caller simply falls back to MySQL.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CacheClient {

    private final StringRedisTemplate redisTemplate;
    private final ObjectMapper objectMapper;          // Spring Boot's shared, pre-configured JSON mapper
    private final CacheStats cacheStats;              // hit / miss counters (lesson 1.7)

    /**
     * Lesson 1.9: stored instead of JSON when MySQL said "no such row".
     * Our cached JSON always starts with '{', so a real value can never look like this.
     */
    static final String NOT_FOUND_MARKER = "__not_found__";

    /** GET key → HIT (value), NOT_FOUND (marker) or MISS (nothing there, unreadable, or Redis unavailable). */
    public <T> CacheLookup<T> get(String key, Class<T> type) {
        CacheLookup<T> lookup = read(key, type);
        record(lookup);
        return lookup;
    }

    /**
     * Lesson 4.2: the same GET, but NOT counted in the hit/miss stats.
     * Used to look again after waiting for a lock: the request was already counted once, as a miss.
     */
    public <T> CacheLookup<T> recheck(String key, Class<T> type) {
        return read(key, type);
    }

    private <T> CacheLookup<T> read(String key, Class<T> type) {
        String json;
        try {
            json = redisTemplate.opsForValue().get(key);
        } catch (DataAccessException ex) {
            log.warn("CacheClient::get::Redis unavailable, treating as miss, key={}: {}", key, ex.getMessage());
            return CacheLookup.miss();
        }
        return toLookup(key, json, type);
    }

    /** A "not found" marker counts as a hit: Redis answered and MySQL was spared. */
    private void record(CacheLookup<?> lookup) {
        if (lookup.isMiss()) {
            cacheStats.recordMiss();
        } else {
            cacheStats.recordHit();
        }
    }

    /**
     * Lesson 2.1: MGET key1 key2 ... in ONE round trip.
     * Returns one answer per key, in the same order as the keys. If Redis is unavailable, every key is a miss.
     */
    public <T> List<CacheLookup<T>> getAll(List<String> keys, Class<T> type) {
        List<String> values;
        try {
            values = redisTemplate.opsForValue().multiGet(keys);
        } catch (DataAccessException ex) {
            log.warn("CacheClient::getAll::Redis unavailable, treating {} keys as misses: {}", keys.size(), ex.getMessage());
            values = null;
        }
        List<CacheLookup<T>> results = new ArrayList<>(keys.size());
        for (int i = 0; i < keys.size(); i++) {
            String json = values == null ? null : values.get(i);    // MGET returns null for a missing key
            CacheLookup<T> lookup = toLookup(keys.get(i), json, type);
            record(lookup);
            results.add(lookup);
        }
        return results;
    }

    /** Turns what Redis returned for one key into HIT / NOT_FOUND / MISS. */
    private <T> CacheLookup<T> toLookup(String key, String json, Class<T> type) {
        if (json == null) {
            return CacheLookup.miss();
        }
        if (NOT_FOUND_MARKER.equals(json)) {
            return CacheLookup.notFound();
        }
        try {
            return CacheLookup.hit(objectMapper.readValue(json, type));
        } catch (JsonProcessingException ex) {
            // e.g. the JSON shape changed after a deploy; reloading from MySQL is always safe.
            log.warn("CacheClient::get::Unreadable cached value, treating as miss, key={}", key);
            return CacheLookup.miss();
        }
    }

    /**
     * Lesson 4.2: SET lockKey token NX EX ttl.
     * NX = "only if the key doesn't exist yet", so only ONE caller can get it. EX = it frees itself after ttl,
     * so a request that crashes while holding it can't block everyone forever.
     * Returns true when we now hold the lock. If Redis is unavailable we also return true: then every request
     * goes to MySQL, exactly like before the lock existed (golden rule: the cache never blocks a page).
     */
    public boolean tryLock(String lockKey, String token, Duration ttl) {
        try {
            return Boolean.TRUE.equals(redisTemplate.opsForValue().setIfAbsent(lockKey, token, ttl));
        } catch (DataAccessException ex) {
            log.warn("CacheClient::tryLock::Redis unavailable, continuing without a lock, key={}: {}", lockKey, ex.getMessage());
            return true;
        }
    }

    /**
     * Lesson 4.2: release the lock, but only if it's still ours (the token matches).
     * If our MySQL read took longer than the lock's TTL, the lock may already belong to someone else,
     * and deleting it would let a third request in.
     * GET, compare, then DEL is two commands, so there's a tiny gap between them; the fully safe version runs
     * both in one Lua script. Here the worst case of that gap is one extra MySQL read.
     */
    public void unlock(String lockKey, String token) {
        try {
            if (token.equals(redisTemplate.opsForValue().get(lockKey))) {
                redisTemplate.delete(lockKey);
            }
        } catch (DataAccessException ex) {
            log.warn("CacheClient::unlock::Redis unavailable, lock will expire by itself, key={}: {}", lockKey, ex.getMessage());
        }
    }

    /** SET key "__not_found__" EX ttl. Keep the ttl short, so a product added later shows up quickly. */
    public void setNotFound(String key, Duration ttl) {
        try {
            redisTemplate.opsForValue().set(key, NOT_FOUND_MARKER, ttl);
        } catch (DataAccessException ex) {
            log.warn("CacheClient::setNotFound::Redis unavailable, marker not cached, key={}: {}", key, ex.getMessage());
        }
    }

    /** SET key json EX ttl. A failure only means the next read is a miss, so we don't throw. */
    public void set(String key, Object value, Duration ttl) {
        try {
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, json, ttl);
        } catch (JsonProcessingException ex) {
            log.warn("CacheClient::set::Could not convert value to JSON, key={}", key);
        } catch (DataAccessException ex) {
            log.warn("CacheClient::set::Redis unavailable, value not cached, key={}: {}", key, ex.getMessage());
        }
    }

    /**
     * Lesson 2.1: store many values in ONE round trip, each with its own TTL.
     * MSET can't set a TTL, so instead we send one SET ... EX per key down a PIPELINE:
     * all commands go out together, and all replies come back together.
     */
    public void setAll(Map<String, ?> values, Supplier<Duration> ttlPerKey) {
        Map<String, String> jsonByKey = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            try {
                jsonByKey.put(key, objectMapper.writeValueAsString(value));
            } catch (JsonProcessingException ex) {
                log.warn("CacheClient::setAll::Could not convert value to JSON, key={}", key);
            }
        });
        try {
            redisTemplate.executePipelined((RedisCallback<Object>) connection -> {
                StringRedisConnection redis = (StringRedisConnection) connection;
                jsonByKey.forEach((key, json) -> redis.setEx(key, ttlPerKey.get().toSeconds(), json));
                return null;                          // replies are collected by executePipelined
            });
        } catch (DataAccessException ex) {
            log.warn("CacheClient::setAll::Redis unavailable, {} values not cached: {}", jsonByKey.size(), ex.getMessage());
        }
    }

    /** DEL key. If this fails, the old value stays until its TTL runs out (TTL is our safety net). */
    public void delete(String key) {
        try {
            redisTemplate.delete(key);
        } catch (DataAccessException ex) {
            log.warn("CacheClient::delete::Redis unavailable, key not deleted, key={}: {}", key, ex.getMessage());
        }
    }
}
