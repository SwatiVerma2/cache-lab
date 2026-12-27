package com.cachelab.store.catalog;

import com.cachelab.store.cache.CacheKeys;
import com.cachelab.store.cache.CacheStats;
import com.cachelab.store.cache.LocalProductCache;
import com.cachelab.store.catalog.repository.ProductRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Starts the whole app against cache_lab_test (MySQL) and Redis drawer 15,
 * and calls the endpoints like a real client would.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ProductControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StringRedisTemplate redisTemplate;

    @Autowired
    private CacheStats cacheStats;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private LocalProductCache localProductCache;

    @BeforeEach
    void emptyServerMemory() {
        localProductCache.clear();       // every test starts with nothing in this server's memory (lesson 5.1)
    }

    @AfterEach
    void cleanUp() {
        redisTemplate.delete(CacheKeys.product(42L));
        redisTemplate.delete(CacheKeys.product(7L));
        redisTemplate.delete(CacheKeys.product(8L));
        redisTemplate.delete(CacheKeys.product(999_999L));
    }

    @Test
    void returnsProductWhenItExists() throws Exception {
        mockMvc.perform(get("/api/v1/products/42"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(42))
                .andExpect(jsonPath("$.data.name").value("Premium Phone #42"))
                .andExpect(jsonPath("$.data.category").value("phones"));
    }

    @Test
    void returns404WhenProductDoesNotExist() throws Exception {
        mockMvc.perform(get("/api/v1/products/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.responseCode").value(404))
                .andExpect(jsonPath("$.errorMessage").value("Product not found: 999999"));
    }

    @Test
    void returns400WhenIdIsNotANumber() throws Exception {
        mockMvc.perform(get("/api/v1/products/abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.responseCode").value(400));
    }

    @Test
    void firstRequestMissesThenServerMemoryThenRedisAnswers() throws Exception {
        String key = CacheKeys.product(7L);
        redisTemplate.delete(key);
        cacheStats.reset();

        mockMvc.perform(get("/api/v1/products/7")).andExpect(status().isOk());   // miss -> MySQL -> Redis + memory
        mockMvc.perform(get("/api/v1/products/7")).andExpect(status().isOk());   // server memory, Redis not asked
        localProductCache.clear();                                                // e.g. the 5 s copy expired
        mockMvc.perform(get("/api/v1/products/7")).andExpect(status().isOk());   // hit -> Redis

        assertThat(cacheStats.snapshot().misses()).isEqualTo(1);
        assertThat(cacheStats.snapshot().localHits()).isEqualTo(1);
        assertThat(cacheStats.snapshot().hits()).isEqualTo(1);
        assertThat(redisTemplate.hasKey(key)).isTrue();
        assertThat(redisTemplate.getExpire(key)).isBetween(590L, 720L);          // 10 min + up to 2 min jitter
    }

    @Test
    void missingProductIsRememberedSoMySqlIsAskedOnlyOnce() throws Exception {
        String key = CacheKeys.product(999_999L);
        redisTemplate.delete(key);
        cacheStats.reset();

        mockMvc.perform(get("/api/v1/products/999999")).andExpect(status().isNotFound());  // miss -> MySQL -> marker
        mockMvc.perform(get("/api/v1/products/999999")).andExpect(status().isNotFound());  // marker -> Redis only

        assertThat(cacheStats.snapshot().misses()).isEqualTo(1);
        assertThat(cacheStats.snapshot().hits()).isEqualTo(1);
        assertThat(redisTemplate.opsForValue().get(key)).isEqualTo("__not_found__");
        assertThat(redisTemplate.getExpire(key)).isBetween(1L, 60L);                       // short TTL
    }

    @Test
    void adminEndpointShowsTheCounters() throws Exception {
        cacheStats.reset();
        mockMvc.perform(get("/api/v1/products/7"));
        mockMvc.perform(get("/api/v1/products/7"));

        mockMvc.perform(get("/api/v1/admin/cache-stats"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.localHits").value(1))       // second request: server memory
                .andExpect(jsonPath("$.data.hits").value(0))
                .andExpect(jsonPath("$.data.misses").value(1))
                .andExpect(jsonPath("$.data.hitRatioPercent").value(50.0));
    }

    @Test
    void priceUpdateDeletesTheCachedCopy() throws Exception {
        String key = CacheKeys.product(8L);
        BigDecimal originalPrice = productRepository.findById(8L).orElseThrow().getPrice();
        try {
            mockMvc.perform(get("/api/v1/products/8")).andExpect(status().isOk());   // fills the cache
            assertThat(redisTemplate.hasKey(key)).isTrue();

            mockMvc.perform(putPrice(8L, "12345.67"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.message").value("Price updated"))
                    .andExpect(jsonPath("$.data.price").value(12345.67));

            assertThat(redisTemplate.hasKey(key)).isFalse();                         // old copy is gone

            cacheStats.reset();
            mockMvc.perform(get("/api/v1/products/8"))                               // miss -> MySQL -> new price
                    .andExpect(jsonPath("$.data.price").value(12345.67));
            assertThat(cacheStats.snapshot().misses()).isEqualTo(1);
        } finally {
            mockMvc.perform(putPrice(8L, originalPrice.toPlainString()));            // leave the test data as it was
        }
    }

    @Test
    void priceUpdateRejectsBadInput() throws Exception {
        mockMvc.perform(putPrice(8L, "-5"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        mockMvc.perform(putPrice(8L, "\"abc\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorMessage").value("Request body is missing or malformed"));
    }

    @Test
    void priceUpdateReturns404ForUnknownProduct() throws Exception {
        mockMvc.perform(putPrice(999_999L, "10.00"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errorMessage").value("Product not found: 999999"));
    }

    @Test
    void categoryPageComesFromMySqlFirstThenFromRedisInOneMget() throws Exception {
        List<String> keys = productRepository.findIdsByCategory("phones", PageRequest.of(0, 5)).stream()
                .map(CacheKeys::product).toList();
        redisTemplate.delete(keys);
        try {
            cacheStats.reset();
            mockMvc.perform(get("/api/v1/products").param("category", "phones").param("size", "5"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.items.length()").value(5))
                    .andExpect(jsonPath("$.data.items[*].category", everyItem(is("phones"))))
                    .andExpect(jsonPath("$.data.items[0].id").value(2));               // phones start at id 2
            assertThat(cacheStats.snapshot().misses()).isEqualTo(5);                   // first visit: all from MySQL
            assertThat(redisTemplate.countExistingKeys(keys)).isEqualTo(5);            // ...and now cached

            cacheStats.reset();
            mockMvc.perform(get("/api/v1/products").param("category", "phones").param("size", "5"))
                    .andExpect(status().isOk());
            assertThat(cacheStats.snapshot().hits()).isEqualTo(5);                     // second visit: all Redis
            assertThat(cacheStats.snapshot().misses()).isZero();
        } finally {
            redisTemplate.delete(keys);
        }
    }

    @Test
    void categoryPageRejectsBadInput() throws Exception {
        mockMvc.perform(get("/api/v1/products").param("category", "phones").param("size", "500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"));

        mockMvc.perform(get("/api/v1/products"))                                       // no category
                .andExpect(status().isBadRequest());
    }

    private static MockHttpServletRequestBuilder putPrice(Long productId, String priceJson) {
        return put("/api/v1/products/" + productId + "/price")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"price\": " + priceJson + "}");
    }
}
