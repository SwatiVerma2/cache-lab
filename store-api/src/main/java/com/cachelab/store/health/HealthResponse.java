package com.cachelab.store.health;

/**
 * Response DTO for GET /health. A Java record: an immutable class whose
 * constructor, getters, equals and toString are generated for us.
 */
public record HealthResponse(HealthStatus mysql, HealthStatus redis) {

    public boolean isHealthy() {
        return mysql == HealthStatus.UP && redis == HealthStatus.UP;
    }
}
