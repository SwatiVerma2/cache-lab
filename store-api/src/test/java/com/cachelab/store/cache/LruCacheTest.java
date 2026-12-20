package com.cachelab.store.cache;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Plain unit test: no Spring, no Redis. Capacity 3 keeps every scenario easy to follow.
 */
class LruCacheTest {

    @Test
    void fullCacheEvictsTheLeastRecentlyUsedEntry() {
        LruCache<String, String> cache = new LruCache<>(3);
        cache.put("A", "apple");
        cache.put("B", "banana");
        cache.put("C", "cherry");                 // order: C, B, A

        cache.put("D", "date");                   // full → A (least recent) is evicted

        assertThat(cache.get("A")).isEmpty();
        assertThat(cache.keysMostRecentFirst()).isEqualTo(List.of("D", "C", "B"));
    }

    @Test
    void readingAnEntryProtectsItFromEviction() {
        LruCache<String, String> cache = new LruCache<>(3);
        cache.put("A", "apple");
        cache.put("B", "banana");
        cache.put("C", "cherry");                 // order: C, B, A

        cache.get("A");                           // A is used again → order: A, C, B
        cache.put("D", "date");                   // full → B is now the least recent

        assertThat(cache.get("A")).contains("apple");
        assertThat(cache.get("B")).isEmpty();
    }

    @Test
    void updatingAKeyReplacesTheValueAndMakesItMostRecent() {
        LruCache<String, String> cache = new LruCache<>(3);
        cache.put("A", "apple");
        cache.put("B", "banana");
        cache.put("C", "cherry");

        cache.put("A", "apricot");                // update, not a new entry → order: A, C, B
        cache.put("D", "date");                   // B evicted

        assertThat(cache.size()).isEqualTo(3);
        assertThat(cache.get("A")).contains("apricot");
        assertThat(cache.get("B")).isEmpty();
    }

    @Test
    void unknownKeyIsAMiss() {
        assertThat(new LruCache<String, String>(3).get("nope")).isEmpty();
    }

    @Test
    void capacityMustBeAtLeastOne() {
        assertThatThrownBy(() -> new LruCache<String, String>(0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
