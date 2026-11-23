package com.hospital.doctor.cache;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.hospital.doctor.dto.DaySlotsResponse;
import com.hospital.doctor.dto.DepartmentResponse;
import com.hospital.doctor.dto.DoctorResponse;
import org.springframework.boot.autoconfigure.cache.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.Jackson2JsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;

import java.time.Duration;
import java.util.List;

/**
 * Caching setup.
 * <ul>
 *   <li>local/test: {@code spring.cache.type=simple} (in-memory map, nothing to install).</li>
 *   <li>docker/k8s: {@code spring.cache.type=redis}, configured below. Every replica shares the
 *       same Redis, so an eviction on one pod is seen by all of them.</li>
 * </ul>
 * Values are stored as JSON with a FIXED Java type per cache (no class names inside the payload),
 * which keeps entries readable in redis-cli and avoids polymorphic-deserialization attacks.
 */
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    static final String KEY_PREFIX = "doctor-service:";

    /**
     * If Redis is down, log and carry on WITHOUT the cache (read from MySQL) instead of failing the
     * request: the cache is an optimisation, not a source of truth.
     */
    @Override
    public CacheErrorHandler errorHandler() {
        return new LoggingCacheErrorHandler();
    }

    @Bean
    RedisCacheManagerBuilderCustomizer redisCacheCustomizer(ObjectMapper objectMapper) {
        var types = objectMapper.getTypeFactory();
        return builder -> builder
                // Evictions and puts wait for the DB transaction to COMMIT. Otherwise a reader could
                // re-cache the old value between our eviction and the commit.
                .transactionAware()
                .withCacheConfiguration(CacheNames.DEPARTMENTS, cacheConfig(objectMapper,
                        types.constructCollectionType(List.class, DepartmentResponse.class), Duration.ofHours(1)))
                .withCacheConfiguration(CacheNames.DEPARTMENT_DOCTORS, cacheConfig(objectMapper,
                        types.constructCollectionType(List.class, DoctorResponse.class), Duration.ofMinutes(30)))
                .withCacheConfiguration(CacheNames.DOCTOR, cacheConfig(objectMapper,
                        types.constructType(DoctorResponse.class), Duration.ofMinutes(30)))
                .withCacheConfiguration(CacheNames.SLOTS, cacheConfig(objectMapper,
                        types.constructType(DaySlotsResponse.class), Duration.ofMinutes(10)));
    }

    /** TTL is only a safety net; correctness comes from @CacheEvict on every change. */
    static RedisCacheConfiguration cacheConfig(ObjectMapper objectMapper, JavaType type, Duration ttl) {
        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(ttl)
                .disableCachingNullValues()
                .prefixCacheNameWith(KEY_PREFIX)
                .serializeValuesWith(SerializationPair.fromSerializer(new Jackson2JsonRedisSerializer<>(objectMapper, type)));
    }
}
