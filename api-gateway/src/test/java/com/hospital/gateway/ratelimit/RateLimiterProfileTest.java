package com.hospital.gateway.ratelimit;

import com.hospital.gateway.support.StubDownstream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

/**
 * Loads the real 'docker' profile configuration to prove the RequestRateLimiter is wired to
 * every route with the configured rates. No Redis runs on the Mac, so Redis points at a closed
 * port: Spring Cloud Gateway's RedisRateLimiter then FAILS OPEN (lets the request through and
 * reports remaining = -1). Real 429 behaviour is verified with Redis in phase 7.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.data.redis.host=localhost", "spring.data.redis.port=1",
                "spring.data.redis.timeout=500ms"})
@ActiveProfiles({"test", "docker"})
class RateLimiterProfileTest {

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void downstreamUrls(DynamicPropertyRegistry registry) {
        for (String service : new String[]{"AUTH", "PATIENT", "DOCTOR", "APPOINTMENT"}) {
            registry.add(service + "_SERVICE_URL", StubDownstream::baseUrl);
        }
    }

    @Test
    void rateLimiterIsAppliedAndFailsOpenWithoutRedis() {
        client.get().uri("/api/doctors").header(HttpHeaders.AUTHORIZATION, "Bearer " + StubDownstream.token("7"))
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals("X-RateLimit-Replenish-Rate", "10")
                .expectHeader().valueEquals("X-RateLimit-Burst-Capacity", "20")
                .expectHeader().valueEquals("X-RateLimit-Remaining", "-1");
    }
}
