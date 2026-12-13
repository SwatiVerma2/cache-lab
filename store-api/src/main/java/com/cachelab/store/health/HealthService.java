package com.cachelab.store.health;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * Checks that the app can actually reach MySQL and Redis.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HealthService {

    private static final String MYSQL_PING_QUERY = "SELECT 1";
    private static final String REDIS_PING_REPLY = "PONG";

    private final JdbcTemplate jdbcTemplate;
    private final StringRedisTemplate redisTemplate;

    public HealthResponse check() {
        return new HealthResponse(checkMysql(), checkRedis());
    }

    private HealthStatus checkMysql() {
        try {
            jdbcTemplate.queryForObject(MYSQL_PING_QUERY, Integer.class);
            return HealthStatus.UP;
        } catch (DataAccessException ex) {
            log.warn("HealthService::checkMysql::MySQL unreachable: {}", ex.getMessage());
            return HealthStatus.DOWN;
        }
    }

    private HealthStatus checkRedis() {
        try {
            // execute() borrows a connection, runs our code, and always gives the connection back.
            String reply = redisTemplate.execute((RedisConnection connection) -> connection.ping());
            return REDIS_PING_REPLY.equals(reply) ? HealthStatus.UP : HealthStatus.DOWN;
        } catch (DataAccessException ex) {
            log.warn("HealthService::checkRedis::Redis unreachable: {}", ex.getMessage());
            return HealthStatus.DOWN;
        }
    }
}
