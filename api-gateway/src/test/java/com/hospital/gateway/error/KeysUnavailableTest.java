package com.hospital.gateway.error;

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
 * auth-service (and with it the JWKS endpoint) unreachable before the gateway ever fetched the keys:
 * a token cannot be CHECKED, which is our problem, not the client's: 503, not 500 and not 401.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class KeysUnavailableTest {

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry registry) {
        for (String service : new String[]{"PATIENT", "DOCTOR", "APPOINTMENT"}) {
            registry.add(service + "_SERVICE_URL", StubDownstream::baseUrl);
        }
        registry.add("AUTH_SERVICE_URL", UnavailableBackendTest::closedPortUrl);
    }

    @Test
    void tokenThatCannotBeCheckedAnswers503() {
        client.get().uri("/api/doctors")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + StubDownstream.token("42"))
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectHeader().valueEquals(HttpHeaders.RETRY_AFTER, "10")
                .expectBody()
                .jsonPath("$.type").isEqualTo("https://hospital.local/problems/service-unavailable");
    }

    @Test
    void publicEndpointsDoNotNeedTheKeys() {
        client.get().uri("/actuator/health/liveness").exchange().expectStatus().isOk();
    }
}
