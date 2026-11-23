package com.hospital.doctor.cache;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.hospital.doctor.dto.DaySlotsResponse;
import com.hospital.doctor.dto.DoctorResponse;
import com.hospital.doctor.dto.SlotResponse;
import org.junit.jupiter.api.Test;
import org.springframework.cache.interceptor.LoggingCacheErrorHandler;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.connection.RedisConnectionFactory;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * Proves the Redis cache settings WITHOUT a Redis server: every cache is configured, and values
 * survive a JSON round trip with the exact Java type (records, LocalDate/LocalDateTime, lists).
 */
class CacheConfigTest {

    /** Same settings as Spring Boot's auto-configured ObjectMapper (java.time module, ISO dates). */
    private final ObjectMapper objectMapper = JsonMapper.builder().findAndAddModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS).build();

    @Test
    void everyCacheGetsItsOwnTtlAndKeyPrefix() {
        RedisCacheManager.RedisCacheManagerBuilder builder =
                RedisCacheManager.builder(mock(RedisConnectionFactory.class));
        new CacheConfig().redisCacheCustomizer(objectMapper).customize(builder);

        assertThat(builder.getConfiguredCaches()).containsExactlyInAnyOrder(
                CacheNames.DEPARTMENTS, CacheNames.DEPARTMENT_DOCTORS, CacheNames.DOCTOR, CacheNames.SLOTS);
        RedisCacheConfiguration slots = builder.getCacheConfigurationFor(CacheNames.SLOTS).orElseThrow();
        assertThat(slots.getTtlFunction().getTimeToLive(null, null)).isEqualTo(Duration.ofMinutes(10));
        assertThat(slots.getAllowCacheNullValues()).isFalse();
        assertThat(slots.getKeyPrefixFor(CacheNames.SLOTS)).isEqualTo("doctor-service:slots::");
    }

    @Test
    void slotsRoundTripAsPlainJson() {
        LocalDateTime nine = LocalDateTime.of(2026, 12, 1, 9, 0);
        DaySlotsResponse value = new DaySlotsResponse(1L, nine.toLocalDate(), 30, true, false,
                List.of(new SlotResponse(nine, nine.plusMinutes(30))));
        RedisCacheConfiguration config = CacheConfig.cacheConfig(objectMapper,
                objectMapper.constructType(DaySlotsResponse.class), Duration.ofMinutes(10));

        ByteBuffer bytes = config.getValueSerializationPair().write(value);
        String json = StandardCharsets.UTF_8.decode(bytes.duplicate()).toString();

        assertThat(json).contains("\"start\":\"2026-12-01T09:00:00\"").doesNotContain("@class");
        assertThat(config.getValueSerializationPair().read(bytes)).isEqualTo(value);
    }

    @Test
    void listOfDoctorsRoundTripsWithElementType() {
        List<DoctorResponse> value = List.of(new DoctorResponse(1L, 4L, 1L, "Cardiology", "Anil", "Mehta",
                "Cardiology", "a@h.example", "+911140000001", 30, true));
        RedisCacheConfiguration config = CacheConfig.cacheConfig(objectMapper,
                objectMapper.getTypeFactory().constructCollectionType(List.class, DoctorResponse.class),
                Duration.ofMinutes(30));

        Object read = config.getValueSerializationPair().read(config.getValueSerializationPair().write(value));

        assertThat(read).isEqualTo(value);
        assertThat(((List<?>) read).getFirst()).isInstanceOf(DoctorResponse.class);
    }

    @Test
    void cacheErrorsAreLoggedNotThrown() {
        // Redis down -> log and read from the database instead of failing the request
        assertThat(new CacheConfig().errorHandler()).isInstanceOf(LoggingCacheErrorHandler.class);
    }
}
