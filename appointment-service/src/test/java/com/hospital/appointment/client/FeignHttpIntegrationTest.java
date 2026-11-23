package com.hospital.appointment.client;

import com.hospital.appointment.exception.ResourceNotFoundException;
import com.hospital.appointment.web.CorrelationIdFilter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * REAL Feign over HTTP against a tiny JDK HttpServer (no mocks of Feign): JSON mapping, token and
 * correlation-ID relay, error decoding, retries and the read timeout.
 */
@SpringBootTest(properties = "spring.cloud.openfeign.client.config.default.read-timeout=500")
@ActiveProfiles("test")
class FeignHttpIntegrationTest {

    private static final HttpServer SERVER = startStub();
    private static final Map<String, String> LAST_HEADERS = new ConcurrentHashMap<>();
    private static final Map<String, String> LAST_QUERY = new ConcurrentHashMap<>();
    private static final AtomicInteger FAILING_CALLS = new AtomicInteger();

    @Autowired
    private PatientDirectory patients;
    @Autowired
    private DoctorDirectory doctors;
    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    @DynamicPropertySource
    static void urls(DynamicPropertyRegistry registry) {
        String base = "http://localhost:" + SERVER.getAddress().getPort();
        registry.add("hospital.clients.patient-service-url", () -> base);
        registry.add("hospital.clients.doctor-service-url", () -> base);
    }

    @BeforeEach
    void actAsPriya() {
        Jwt jwt = Jwt.withTokenValue("priya-token").header("alg", "RS256").subject("2").build();
        SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
        MDC.put(CorrelationIdFilter.MDC_KEY, "corr-77");
        circuitBreakers.getAllCircuitBreakers().forEach(cb -> cb.reset());
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        MDC.clear();
    }

    @Test
    void relaysTheCallersTokenAndCorrelationIdAndIgnoresUnknownFields() {
        PatientSummary me = patients.me();

        assertThat(me).isEqualTo(new PatientSummary(20L, 2L, "Priya", "Sharma"));
        assertThat(LAST_HEADERS.get("Authorization")).isEqualTo("Bearer priya-token");
        assertThat(LAST_HEADERS.get("X-correlation-id")).isEqualTo("corr-77");
    }

    @Test
    void sendsDateTimesInIsoFormat() {
        SlotValidation result = doctors.validateSlot(1L, LocalDateTime.of(2026, 12, 2, 10, 30));

        assertThat(LAST_QUERY.get("validate")).isEqualTo("start=2026-12-02T10:30:00");
        assertThat(result.valid()).isTrue();
        assertThat(result.end()).isEqualTo(LocalDateTime.of(2026, 12, 2, 11, 0));
    }

    @Test
    void notFoundIsTranslatedToOurOwn404() {
        assertThatThrownBy(() -> doctors.byId(77L))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Doctor 77 not found");
    }

    @Test
    void serverErrorIsRetriedThenReportedAsUnavailable() {
        FAILING_CALLS.set(0);
        assertThatThrownBy(() -> doctors.byId(500L)).isInstanceOf(DownstreamUnavailableException.class);
        assertThat(FAILING_CALLS.get()).isEqualTo(2);
    }

    @Test
    void slowServiceHitsTheReadTimeout() {
        long started = System.nanoTime();
        assertThatThrownBy(() -> doctors.byId(2L))
                .isInstanceOf(DownstreamUnavailableException.class)
                .hasRootCauseInstanceOf(java.net.SocketTimeoutException.class);
        // 2 attempts x 500 ms timeout + 200 ms backoff, far below the 3 s the stub would take
        assertThat((System.nanoTime() - started) / 1_000_000).isLessThan(2_500);
    }

    private static HttpServer startStub() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/api/patients/me", ex -> {
                capture(ex);
                reply(ex, 200, "{\"id\":20,\"userId\":2,\"firstName\":\"Priya\",\"lastName\":\"Sharma\","
                        + "\"bloodGroup\":\"B+\",\"somethingNew\":true}");
            });
            server.createContext("/api/doctors/1/slots/validate", ex -> {
                LAST_QUERY.put("validate", ex.getRequestURI().getQuery());   // decoded (Feign sends %3A)
                reply(ex, 200, "{\"doctorId\":1,\"start\":\"2026-12-02T10:30:00\",\"end\":\"2026-12-02T11:00:00\","
                        + "\"valid\":true,\"reason\":null}");
            });
            server.createContext("/api/doctors/77", ex -> reply(ex, 404, "{\"title\":\"Not found\"}"));
            server.createContext("/api/doctors/500", ex -> {
                FAILING_CALLS.incrementAndGet();
                reply(ex, 500, "{}");
            });
            server.createContext("/api/doctors/2", ex -> {
                sleep(3000);
                reply(ex, 200, "{}");
            });
            server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void capture(HttpExchange ex) {
        ex.getRequestHeaders().forEach((name, values) -> LAST_HEADERS.put(name, values.getFirst()));
    }

    private static void reply(HttpExchange ex, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(status, bytes.length);
        try (var out = ex.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
