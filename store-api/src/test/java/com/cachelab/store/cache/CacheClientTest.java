package com.cachelab.store.cache;

import com.cachelab.store.catalog.dto.ProductResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Talks to the real local Redis, drawer 15 (see application-test.yml), never the project's drawer 1.
 */
@SpringBootTest
@ActiveProfiles("test")
class CacheClientTest {

    private static final String KEY = CacheKeys.product(900_001L);
    private static final String KEY_2 = CacheKeys.product(900_002L);
    private static final String KEY_3 = CacheKeys.product(900_003L);

    @Autowired
    private CacheClient cacheClient;

    @Autowired
    private StringRedisTemplate redisTemplate;   // used only to peek at what was really stored

    @AfterEach
    void cleanUp() {
        redisTemplate.delete(List.of(KEY, KEY_2, KEY_3));
    }

    @Test
    void getAllReturnsOneAnswerPerKeyInTheSameOrder() {
        cacheClient.set(KEY, redShoes(), Duration.ofSeconds(60));
        cacheClient.setNotFound(KEY_3, Duration.ofSeconds(60));

        List<CacheLookup<ProductResponse>> results =
                cacheClient.getAll(List.of(KEY, KEY_2, KEY_3), ProductResponse.class);   // one MGET

        assertThat(results).extracting(CacheLookup::result)
                .containsExactly(CacheLookup.Result.HIT, CacheLookup.Result.MISS, CacheLookup.Result.NOT_FOUND);
        assertThat(results.get(0).value()).isEqualTo(redShoes());
    }

    @Test
    void setAllStoresEveryValueWithATtl() {
        ProductResponse blueShoes = new ProductResponse(900_002L, "Blue shoes", "footwear",
                new BigDecimal("1499.00"), 5, "Test product");

        cacheClient.setAll(Map.of(KEY, redShoes(), KEY_2, blueShoes), () -> Duration.ofSeconds(60));   // one pipeline

        assertThat(cacheClient.get(KEY_2, ProductResponse.class).value()).isEqualTo(blueShoes);
        assertThat(redisTemplate.getExpire(KEY)).isBetween(1L, 60L);
        assertThat(redisTemplate.getExpire(KEY_2)).isBetween(1L, 60L);
    }

    @Test
    void keyFollowsTheNamingPattern() {
        assertThat(KEY).isEqualTo("store:product:v1:900001");
    }

    @Test
    void setThenGetReturnsTheSameObject() {
        ProductResponse shoes = redShoes();

        cacheClient.set(KEY, shoes, Duration.ofSeconds(60));
        CacheLookup<ProductResponse> cached = cacheClient.get(KEY, ProductResponse.class);

        assertThat(cached.isHit()).isTrue();
        assertThat(cached.value()).isEqualTo(shoes);
    }

    @Test
    void valueIsStoredAsReadableJsonWithATtl() {
        cacheClient.set(KEY, redShoes(), Duration.ofSeconds(60));

        String raw = redisTemplate.opsForValue().get(KEY);
        Long secondsLeft = redisTemplate.getExpire(KEY);

        assertThat(raw).contains("\"name\":\"Red shoes\"");
        assertThat(secondsLeft).isBetween(1L, 60L);
    }

    @Test
    void missingKeyIsACacheMiss() {
        assertThat(cacheClient.get(KEY, ProductResponse.class).isMiss()).isTrue();
    }

    @Test
    void deleteRemovesTheKey() {
        cacheClient.set(KEY, redShoes(), Duration.ofSeconds(60));

        cacheClient.delete(KEY);

        assertThat(cacheClient.get(KEY, ProductResponse.class).isMiss()).isTrue();
    }

    @Test
    void unreadableValueIsTreatedAsAMiss() {
        redisTemplate.opsForValue().set(KEY, "this is not json", Duration.ofSeconds(60));

        assertThat(cacheClient.get(KEY, ProductResponse.class).isMiss()).isTrue();
    }

    @Test
    void notFoundMarkerIsStoredWithAShortTtlAndRecognised() {
        cacheClient.setNotFound(KEY, Duration.ofSeconds(60));

        assertThat(redisTemplate.opsForValue().get(KEY)).isEqualTo("__not_found__");
        assertThat(redisTemplate.getExpire(KEY)).isBetween(1L, 60L);
        assertThat(cacheClient.get(KEY, ProductResponse.class).isNotFound()).isTrue();
    }

    private static ProductResponse redShoes() {
        return new ProductResponse(900_001L, "Red shoes", "footwear", new BigDecimal("1299.00"), 10, "Test product");
    }
}
