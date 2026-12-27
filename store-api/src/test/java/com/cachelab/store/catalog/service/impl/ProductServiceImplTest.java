package com.cachelab.store.catalog.service.impl;

import com.cachelab.store.cache.CacheClient;
import com.cachelab.store.cache.CacheLookup;
import com.cachelab.store.cache.CacheStats;
import com.cachelab.store.cache.LocalProductCache;
import com.cachelab.store.catalog.dto.ProductPageResponse;
import com.cachelab.store.catalog.dto.ProductResponse;
import com.cachelab.store.catalog.entity.Product;
import com.cachelab.store.catalog.exception.ProductNotFoundException;
import com.cachelab.store.catalog.repository.ProductRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.support.TransactionCallback;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit test: no Spring, no Redis, no MySQL. Mockito gives us fake CacheClient and ProductRepository objects,
 * so we can test ONLY the cache-aside decisions in ProductServiceImpl.
 */
@ExtendWith(MockitoExtension.class)
class ProductServiceImplTest {

    private static final String KEY_42 = "store:product:v1:42";
    private static final String KEY_999999 = "store:product:v1:999999";
    private static final String LOCK_42 = "store:lock:product:v1:42";
    private static final String LOCK_999999 = "store:lock:product:v1:999999";

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CacheClient cacheClient;

    @Mock
    private LocalProductCache localProductCache;     // unstubbed get(...) returns Optional.empty(): a local miss

    @Mock
    private CacheStats cacheStats;

    @Mock
    private TransactionTemplate transactionTemplate;

    @InjectMocks
    private ProductServiceImpl productService;

    @Test
    void serverMemoryHitNeverTouchesRedisOrMySql() {
        ProductResponse inMemory = response(42);
        when(localProductCache.get(42L)).thenReturn(Optional.of(inMemory));

        assertThat(productService.getById(42L)).isEqualTo(inMemory);
        verify(cacheStats).recordLocalHit();
        verifyNoInteractions(cacheClient, productRepository);                // no network call at all
    }

    @Test
    void cacheHitNeverTouchesMySql() {
        ProductResponse cached = new ProductResponse(42L, "Premium Phone #42", "phones",
                new BigDecimal("3658.80"), 302, "From Redis");
        when(cacheClient.get(KEY_42, ProductResponse.class)).thenReturn(CacheLookup.hit(cached));

        ProductResponse result = productService.getById(42L);

        assertThat(result).isEqualTo(cached);
        verifyNoInteractions(productRepository);                        // MySQL was never asked
        verify(localProductCache).put(42L, cached);                     // next time this server skips Redis
    }

    @Test
    void cacheMissLoadsFromMySqlAndFillsTheCacheWithAJitteredTtl() {
        when(cacheClient.get(KEY_42, ProductResponse.class)).thenReturn(CacheLookup.miss());
        when(cacheClient.tryLock(eq(LOCK_42), anyString(), any())).thenReturn(true);      // we get the lock
        when(cacheClient.recheck(KEY_42, ProductResponse.class)).thenReturn(CacheLookup.miss());
        when(productRepository.findById(42L)).thenReturn(Optional.of(product42()));

        ProductResponse result = productService.getById(42L);

        assertThat(result.name()).isEqualTo("Premium Phone #42");
        ArgumentCaptor<Duration> ttl = ArgumentCaptor.forClass(Duration.class);
        verify(cacheClient).set(eq(KEY_42), eq(result), ttl.capture());
        assertThat(ttl.getValue()).isBetween(Duration.ofMinutes(10), Duration.ofMinutes(12)); // 10 min + jitter
        verify(cacheStats).recordDbLoad();
        verify(cacheClient).unlock(eq(LOCK_42), anyString());                             // lock released
        verify(localProductCache).put(42L, result);                                       // and kept in memory
    }

    @Test
    void lockHolderSkipsMySqlIfTheCacheWasFilledMeanwhile() {
        ProductResponse cached = response(42);
        when(cacheClient.get(KEY_42, ProductResponse.class)).thenReturn(CacheLookup.miss());
        when(cacheClient.tryLock(eq(LOCK_42), anyString(), any())).thenReturn(true);
        when(cacheClient.recheck(KEY_42, ProductResponse.class)).thenReturn(CacheLookup.hit(cached)); // double check

        assertThat(productService.getById(42L)).isEqualTo(cached);
        verifyNoInteractions(productRepository);
        verify(cacheClient).unlock(eq(LOCK_42), anyString());
    }

    @Test
    void requestWithoutTheLockWaitsAndGetsTheWinnersCopy() {
        ProductResponse filledByWinner = response(42);
        when(cacheClient.get(KEY_42, ProductResponse.class)).thenReturn(CacheLookup.miss());
        when(cacheClient.tryLock(eq(LOCK_42), anyString(), any())).thenReturn(false);     // someone else holds it
        when(cacheClient.recheck(KEY_42, ProductResponse.class)).thenReturn(CacheLookup.hit(filledByWinner));

        assertThat(productService.getById(42L)).isEqualTo(filledByWinner);
        verifyNoInteractions(productRepository);                                          // MySQL never asked
        verify(cacheClient, never()).unlock(anyString(), anyString());                    // not ours to release
    }

    @Test
    void requestGivesUpWaitingAndLoadsMySqlItself() {
        when(cacheClient.get(KEY_42, ProductResponse.class)).thenReturn(CacheLookup.miss());
        when(cacheClient.tryLock(eq(LOCK_42), anyString(), any())).thenReturn(false);     // lock never free
        when(cacheClient.recheck(KEY_42, ProductResponse.class)).thenReturn(CacheLookup.miss()); // never filled
        when(productRepository.findById(42L)).thenReturn(Optional.of(product42()));

        assertThat(productService.getById(42L).name()).isEqualTo("Premium Phone #42");    // page still works
        verify(productRepository).findById(42L);
    }

    @Test
    void missingProductIsRememberedForAShortTime() {
        when(cacheClient.get(KEY_999999, ProductResponse.class)).thenReturn(CacheLookup.miss());
        when(cacheClient.tryLock(eq(LOCK_999999), anyString(), any())).thenReturn(true);
        when(cacheClient.recheck(KEY_999999, ProductResponse.class)).thenReturn(CacheLookup.miss());
        when(productRepository.findById(999_999L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.getById(999_999L))
                .isInstanceOf(ProductNotFoundException.class);
        verify(cacheClient).setNotFound(KEY_999999, Duration.ofSeconds(60));   // marker for 60 s
        verify(cacheClient, never()).set(anyString(), any(), any());          // no product copy
        verify(cacheClient).unlock(eq(LOCK_999999), anyString());             // released even on a 404
        verify(localProductCache, never()).put(any(), any());                 // "not found" stays in Redis only
    }

    @Test
    void knownMissingProductNeverTouchesMySql() {
        when(cacheClient.get(KEY_999999, ProductResponse.class)).thenReturn(CacheLookup.notFound());

        assertThatThrownBy(() -> productService.getById(999_999L))
                .isInstanceOf(ProductNotFoundException.class);
        verifyNoInteractions(productRepository);                                // answered by Redis
    }

    @Test
    void priceUpdateWritesMySqlFirstThenDeletesTheKey() {
        runTransactionBlocksDirectly();
        when(productRepository.updatePrice(42L, new BigDecimal("4999.00"))).thenReturn(1);
        Product updated = product42();
        updated.setPrice(new BigDecimal("4999.00"));
        when(productRepository.findById(42L)).thenReturn(Optional.of(updated));

        ProductResponse result = productService.updatePrice(42L, new BigDecimal("4999.00"));

        assertThat(result.price()).isEqualByComparingTo("4999.00");
        InOrder order = inOrder(productRepository, cacheClient, localProductCache);
        order.verify(productRepository).updatePrice(42L, new BigDecimal("4999.00"));   // 1. MySQL
        order.verify(cacheClient).delete(KEY_42);                                     // 2. then Redis
        order.verify(localProductCache).evict(42L);                                   // 3. and this server's copy
        verify(cacheClient, never()).set(anyString(), any(), any());                  // deleted, not overwritten
    }

    @Test
    void priceUpdateForMissingProductThrowsAndDeletesNothing() {
        runTransactionBlocksDirectly();
        when(productRepository.updatePrice(999_999L, BigDecimal.TEN)).thenReturn(0);   // no row matched

        assertThatThrownBy(() -> productService.updatePrice(999_999L, BigDecimal.TEN))
                .isInstanceOf(ProductNotFoundException.class);
        verify(cacheClient, never()).delete(anyString());
    }

    @Test
    void categoryPageFullyInRedisNeverLoadsProductRows() {
        when(productRepository.findIdsByCategory(eq("phones"), any(Pageable.class))).thenReturn(List.of(2L, 10L));
        when(cacheClient.getAll(List.of(key(2), key(10)), ProductResponse.class))
                .thenReturn(List.of(CacheLookup.hit(response(2)), CacheLookup.hit(response(10))));

        ProductPageResponse page = productService.listByCategory("phones", 0, 20);

        assertThat(page.items()).extracting(ProductResponse::id).containsExactly(2L, 10L);
        verify(productRepository, never()).findAllById(any());          // no product rows from MySQL
        verify(cacheClient, never()).setAll(any(), any());
    }

    @Test
    void categoryPageLoadsOnlyTheMissingProductsInOneQuery() {
        when(productRepository.findIdsByCategory(eq("phones"), any(Pageable.class))).thenReturn(List.of(2L, 10L, 18L));
        when(cacheClient.getAll(List.of(key(2), key(10), key(18)), ProductResponse.class))
                .thenReturn(List.of(CacheLookup.hit(response(2)), CacheLookup.miss(), CacheLookup.notFound()));
        // MySQL may return rows in any order; the page must still follow the id order.
        when(productRepository.findAllById(List.of(10L, 18L))).thenReturn(List.of(row(18), row(10)));

        ProductPageResponse page = productService.listByCategory("phones", 0, 20);

        assertThat(page.items()).extracting(ProductResponse::id).containsExactly(2L, 10L, 18L);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<Map<String, ?>> cachedNow = ArgumentCaptor.forClass(Map.class);
        verify(cacheClient).setAll(cachedNow.capture(), any());
        assertThat(cachedNow.getValue()).containsOnlyKeys(key(10), key(18));   // only the misses are stored
    }

    @Test
    void emptyCategoryPageDoesNotTouchRedis() {
        when(productRepository.findIdsByCategory(eq("toys"), any(Pageable.class))).thenReturn(List.of());

        assertThat(productService.listByCategory("toys", 0, 20).items()).isEmpty();
        verifyNoInteractions(cacheClient);
    }

    @Test
    void prewarmLoadsTheProductsInOneQueryAndCachesThemAll() {
        when(productRepository.findAllById(List.of(1L, 2L, 3L))).thenReturn(List.of(row(1), row(2)));   // 3 doesn't exist

        int warmed = productService.prewarm(List.of(1L, 2L, 3L));

        assertThat(warmed).isEqualTo(2);
        ArgumentCaptor<Map<String, ProductResponse>> cachedNow = ArgumentCaptor.forClass(Map.class);
        verify(cacheClient).setAll(cachedNow.capture(), any());                 // one pipelined round trip
        assertThat(cachedNow.getValue()).containsOnlyKeys(key(1), key(2));
        verify(cacheClient, never()).get(anyString(), any());                   // pre-warm doesn't read Redis first
    }

    @Test
    void prewarmWithNoIdsTouchesNothing() {
        assertThat(productService.prewarm(List.of())).isZero();

        verifyNoInteractions(productRepository, cacheClient);
    }

    private static String key(long id) {
        return "store:product:v1:" + id;
    }

    private static ProductResponse response(long id) {
        return new ProductResponse(id, "Phone #" + id, "phones", new BigDecimal("999.00"), 10, "From Redis");
    }

    private static Product row(long id) {
        Product product = new Product();
        product.setId(id);
        product.setName("Phone #" + id);
        product.setCategory("phones");
        product.setPrice(new BigDecimal("999.00"));
        product.setStock(10);
        product.setDescription("From MySQL");
        return product;
    }

    /** The fake TransactionTemplate simply runs the block it is given (no real transaction in a unit test). */
    private void runTransactionBlocksDirectly() {
        when(transactionTemplate.execute(any()))
                .thenAnswer(call -> call.<TransactionCallback<?>>getArgument(0).doInTransaction(null));
    }

    private static Product product42() {
        Product product = new Product();
        product.setId(42L);
        product.setName("Premium Phone #42");
        product.setCategory("phones");
        product.setPrice(new BigDecimal("3658.80"));
        product.setStock(302);
        product.setDescription("From MySQL");
        return product;
    }
}
