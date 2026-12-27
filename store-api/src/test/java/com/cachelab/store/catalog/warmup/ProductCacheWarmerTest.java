package com.cachelab.store.catalog.warmup;

import com.cachelab.store.catalog.service.ProductService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Unit test (no Spring): which ids the warmer asks for, in which batches, and that a failure never escapes. */
@ExtendWith(MockitoExtension.class)
class ProductCacheWarmerTest {

    @Mock
    private ProductService productService;

    @Test
    void warmsIdsOneToCountInBatches() {
        when(productService.prewarm(any())).thenAnswer(call -> call.<List<Long>>getArgument(0).size());

        new ProductCacheWarmer(productService, 5, 2).warmUp();

        InOrder order = inOrder(productService);
        order.verify(productService).prewarm(List.of(1L, 2L));
        order.verify(productService).prewarm(List.of(3L, 4L));
        order.verify(productService).prewarm(List.of(5L));            // last batch is smaller
        order.verifyNoMoreInteractions();
    }

    @Test
    void mySqlFailureStopsWarmingButNeverStopsTheApp() {
        when(productService.prewarm(any())).thenThrow(new DataAccessResourceFailureException("MySQL is down"));

        assertThatCode(() -> new ProductCacheWarmer(productService, 1000, 500).warmUp()).doesNotThrowAnyException();

        verify(productService, times(1)).prewarm(any());               // gave up after the first failed batch
    }

    @Test
    void countZeroWarmsNothing() {
        new ProductCacheWarmer(productService, 0, 500).warmUp();

        verifyNoInteractions(productService);
    }
}
