package com.cachelab.store.health;

import com.cachelab.store.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * GET /health: can the app reach MySQL and Redis?
 * Public on purpose: load balancers and monitoring call it without a login.
 */
@Slf4j
@RestController
@RequestMapping("/health")
@RequiredArgsConstructor
public class HealthController {

    private final HealthService healthService;

    @GetMapping
    public ResponseEntity<ApiResponse<HealthResponse>> health() {
        log.debug("HealthController::health");
        HealthResponse result = healthService.check();

        HttpStatus status = result.isHealthy() ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE;
        String message = result.isHealthy() ? "All dependencies are up" : "A dependency is down";
        return ResponseEntity.status(status).body(new ApiResponse<>(result, status.value(), message));
    }
}
