package com.cachelab.store.admin;

import com.cachelab.store.cache.CacheStats;
import com.cachelab.store.cache.CacheStatsResponse;
import com.cachelab.store.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Admin endpoints for watching the cache.
 * Unprotected ONLY because this is a local learning project; in a real service these need admin auth.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admin/cache-stats")
@RequiredArgsConstructor
public class AdminController {

    private final CacheStats cacheStats;

    @GetMapping
    public ResponseEntity<ApiResponse<CacheStatsResponse>> getStats() {
        return ResponseEntity.ok(new ApiResponse<>(cacheStats.snapshot()));
    }

    @PostMapping("/reset")
    public ResponseEntity<ApiResponse<CacheStatsResponse>> reset() {
        log.info("AdminController::reset::cache stats reset");
        cacheStats.reset();
        return ResponseEntity.ok(new ApiResponse<>(cacheStats.snapshot()));
    }
}
