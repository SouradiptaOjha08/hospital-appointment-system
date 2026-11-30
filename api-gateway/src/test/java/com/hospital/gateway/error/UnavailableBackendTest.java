package com.hospital.gateway.error;

import com.hospital.gateway.support.StubDownstream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.ServerSocket;

/**
 * The real gateway with appointment-service pointing at a port where nothing listens (like a Kubernetes
 * Service without ready pods): 503 + Retry-After instead of a generic 500 (PROGRESS issue 21).
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class UnavailableBackendTest {

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry registry) {
        for (String service : new String[]{"AUTH", "PATIENT", "DOCTOR"}) {
            registry.add(service + "_SERVICE_URL", StubDownstream::baseUrl);
        }
        registry.add("APPOINTMENT_SERVICE_URL", UnavailableBackendTest::closedPortUrl);
    }

    /** A port that was free a moment ago: connecting to it is refused. */
    static String closedPortUrl() {
        try (ServerSocket socket = new ServerSocket(0)) {
            return "http://localhost:" + socket.getLocalPort();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Test
    void unreachableServiceAnswers503WithRetryAfter() {
        client.get().uri("/api/appointments/7")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + StubDownstream.token("42"))
                .header("X-Correlation-Id", "trace-503")
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectHeader().valueEquals(HttpHeaders.RETRY_AFTER, "10")
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON)
                .expectBody()
                .jsonPath("$.type").isEqualTo("https://hospital.local/problems/service-unavailable")
                .jsonPath("$.status").isEqualTo(503)
                .jsonPath("$.instance").isEqualTo("/api/appointments/7")
                .jsonPath("$.correlationId").isEqualTo("trace-503");
    }

    @Test
    void otherRoutesStillWork() {
        client.get().uri("/api/doctors")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + StubDownstream.token("42"))
                .exchange()
                .expectStatus().isOk();
    }
}
