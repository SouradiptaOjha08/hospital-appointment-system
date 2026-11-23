package com.hospital.gateway;

import com.hospital.gateway.support.StubDownstream;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The real gateway (Netty, random port) in front of {@link StubDownstream}:
 * routing, JWT validation against a real JWKS, correlation IDs and CORS.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GatewayRoutingSecurityTest {

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void downstreamUrls(DynamicPropertyRegistry registry) {
        for (String service : new String[]{"AUTH", "PATIENT", "DOCTOR", "APPOINTMENT"}) {
            registry.add(service + "_SERVICE_URL", StubDownstream::baseUrl);
        }
    }

    @ParameterizedTest(name = "{0} is routed")
    @CsvSource({"/api/patients/me", "/api/doctors?departmentId=1", "/api/departments",
            "/api/appointments/7", "/api/auth/me"})
    void validTokenIsRoutedWithHeadersForwarded(String path) {
        String token = StubDownstream.token("42");

        client.get().uri(path).header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.authorization").isEqualTo("Bearer " + token) // services re-validate it
                .jsonPath("$.correlationId").exists();
    }

    @Test
    void correlationIdIsKeptAndReturnedOnce() {
        client.get().uri("/api/doctors").header(HttpHeaders.AUTHORIZATION, "Bearer " + StubDownstream.token("1"))
                .header("X-Correlation-Id", "trace-123")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().values("X-Correlation-Id", v -> assertThat(v).containsExactly("trace-123"))
                .expectBody().jsonPath("$.correlationId").isEqualTo("trace-123");
    }

    @Test
    void missingTokenIsRejectedAtTheEdgeAsProblemJson() {
        client.get().uri("/api/appointments")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader().exists("X-Correlation-Id")
                .expectBody()
                .jsonPath("$.type").isEqualTo("https://hospital.local/problems/unauthorized")
                .jsonPath("$.instance").isEqualTo("/api/appointments")
                .jsonPath("$.correlationId").exists();
    }

    @Test
    void expiredTokenIsRejected() {
        Instant past = Instant.now().minusSeconds(3600);
        String expired = StubDownstream.token(StubDownstream.key(), StubDownstream.ISSUER, "42",
                past, past.plusSeconds(600));

        assertRejected(expired);
    }

    @Test
    void tokenFromAnotherIssuerIsRejected() {
        Instant now = Instant.now();
        assertRejected(StubDownstream.token(StubDownstream.key(), "evil-issuer", "42", now, now.plusSeconds(600)));
    }

    @Test
    void tokenSignedWithUnknownKeyIsRejected() {
        RSAKey attackerKey = StubDownstream.generateKey("test-key"); // same kid, different key
        Instant now = Instant.now();
        assertRejected(StubDownstream.token(attackerKey, StubDownstream.ISSUER, "42", now, now.plusSeconds(600)));
    }

    @Test
    void loginAndRegisterArePublic() {
        client.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.path").isEqualTo("/api/auth/login");
        client.post().uri("/api/auth/register").contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange()
                .expectStatus().isOk();
    }

    @ParameterizedTest(name = "{0} docs are proxied without a token")
    @CsvSource({"auth-service", "patient-service", "doctor-service", "appointment-service"})
    void serviceApiDocsAreProxiedToTheirV3Endpoint(String service) {
        client.get().uri("/api-docs/" + service)
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.path").isEqualTo("/v3/api-docs");
    }

    @Test
    void swaggerUiListsAllFourServices() {
        client.get().uri("/v3/api-docs/swagger-config")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.urls.length()").isEqualTo(4)
                .jsonPath("$.urls[?(@.name == 'appointment-service')].url").isEqualTo("/api-docs/appointment-service");
        client.get().uri("/swagger-ui.html").exchange().expectStatus().is3xxRedirection();
    }

    @Test
    void unknownPathIsNotFound() {
        client.get().uri("/api/unknown").header(HttpHeaders.AUTHORIZATION, "Bearer " + StubDownstream.token("1"))
                .exchange()
                .expectStatus().isNotFound();
    }

    @Test
    void corsPreflightFromAllowedOriginIsAnsweredWithoutToken() {
        client.options().uri("/api/appointments")
                .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Idempotency-Key")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000");
    }

    @Test
    void corsPreflightFromUnknownOriginIsRefused() {
        client.options().uri("/api/appointments")
                .header(HttpHeaders.ORIGIN, "https://evil.example")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .exchange()
                .expectStatus().isForbidden();
    }

    private void assertRejected(String token) {
        client.get().uri("/api/patients/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.detail").isEqualTo("The access token is invalid or has expired");
    }
}
