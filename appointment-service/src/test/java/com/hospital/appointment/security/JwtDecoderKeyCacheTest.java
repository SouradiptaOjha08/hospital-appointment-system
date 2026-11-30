package com.hospital.appointment.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The JwtDecoder from {@link SecurityConfig} against a tiny HTTP server standing in for auth-service's
 * /.well-known/jwks.json (PROGRESS issue 24, ADR 32): public keys are cached without expiry, fetched
 * again only for an unknown key id, and an unreachable auth-service is a server-side error.
 */
class JwtDecoderKeyCacheTest {

    private static final String ISSUER = "hospital-auth";

    private final AtomicReference<String> jwks = new AtomicReference<>();
    private final AtomicInteger fetches = new AtomicInteger();
    private HttpServer authService;
    private boolean authServiceRunning;
    private RSAKey key1;
    private RSAKey key2;
    private JwtDecoder decoder;
    private String jwkSetUri;
    private final ConcurrentMapCache keyCache = new ConcurrentMapCache("jwks");

    @BeforeEach
    void startFakeAuthService() throws Exception {
        key1 = new RSAKeyGenerator(2048).keyID("key-1").generate();
        key2 = new RSAKeyGenerator(2048).keyID("key-2").generate();
        jwks.set(new JWKSet(key1.toPublicJWK()).toString());
        authService = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
        authService.createContext("/.well-known/jwks.json", exchange -> {
            fetches.incrementAndGet();
            byte[] body = jwks.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        authService.start();
        authServiceRunning = true;
        jwkSetUri = "http://localhost:" + authService.getAddress().getPort() + "/.well-known/jwks.json";
        decoder = SecurityConfig.buildJwtDecoder(jwkSetUri, ISSUER, keyCache);
    }

    @AfterEach
    void stopFakeAuthService() {
        stopAuthService();
    }

    @Test
    void theKeySetIsKeptInTheGivenCacheWhichHasNoExpiry() throws Exception {
        decoder.decode(token(key1, "1"));

        // Spring's default path (no cache given) uses Nimbus' own 5-minute cache and leaves this one empty.
        assertThat(keyCache.get(jwkSetUri)).isNotNull();
        assertThat(keyCache.get(jwkSetUri).get().toString()).contains("key-1");
    }

    @Test
    void validTokensKeepWorkingWhileAuthServiceIsDown() throws Exception {
        assertThat(decoder.decode(token(key1, "1")).getSubject()).isEqualTo("1");

        stopAuthService();

        assertThat(decoder.decode(token(key1, "2")).getSubject()).isEqualTo("2");
        assertThat(fetches).hasValue(1);
    }

    @Test
    void aRotatedKeyIsFetchedOnFirstUse() throws Exception {
        decoder.decode(token(key1, "1"));
        jwks.set(new JWKSet(List.of(key1.toPublicJWK(), key2.toPublicJWK())).toString());

        assertThat(decoder.decode(token(key2, "2")).getSubject()).isEqualTo("2");
        assertThat(decoder.decode(token(key1, "3")).getSubject()).isEqualTo("3");
        assertThat(fetches).hasValue(2);
    }

    @Test
    void unknownKeyWhileAuthServiceIsDownIsAServerSideError() throws Exception {
        decoder.decode(token(key1, "1"));
        stopAuthService();

        // JwtException but NOT BadJwtException: Spring turns it into AuthenticationServiceException -> 503
        assertThatThrownBy(() -> decoder.decode(token(key2, "2")))
                .isInstanceOf(JwtException.class)
                .isNotInstanceOf(BadJwtException.class);
    }

    @Test
    void unknownKeyWhileAuthServiceIsUpIsABadToken() throws Exception {
        decoder.decode(token(key1, "1"));

        assertThatThrownBy(() -> decoder.decode(token(key2, "2"))).isInstanceOf(BadJwtException.class);
    }

    private void stopAuthService() {
        if (authServiceRunning) {
            authService.stop(0);
            authServiceRunning = false;
        }
    }

    private static String token(RSAKey key, String subject) throws JOSEException {
        Instant now = Instant.now();
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .subject(subject)
                .jwtID(UUID.randomUUID().toString())
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(600)))
                .build();
        SignedJWT jwt = new SignedJWT(new JWSHeader.Builder(JWSAlgorithm.RS256).keyID(key.getKeyID()).build(), claims);
        jwt.sign(new RSASSASigner(key));
        return jwt.serialize();
    }
}
