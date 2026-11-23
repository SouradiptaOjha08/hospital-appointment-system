package com.hospital.gateway.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import reactor.core.publisher.Mono;
import reactor.netty.DisposableServer;
import reactor.netty.http.server.HttpServer;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays the role of ALL downstream services in gateway tests (one in-process Netty server):
 * <ul>
 *   <li>GET /.well-known/jwks.json serves the public half of a test RSA key, like auth-service.</li>
 *   <li>Any other request is echoed back as JSON (method, path, Authorization, X-Correlation-Id),
 *       so tests can see exactly what the gateway forwarded.</li>
 * </ul>
 * Tokens minted by {@link #token} are signed with the matching private key.
 */
public final class StubDownstream {

    public static final String ISSUER = "hospital-auth";

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final RSAKey KEY = generateKey("test-key");
    private static final DisposableServer SERVER = start();

    private StubDownstream() {
    }

    public static String baseUrl() {
        return "http://localhost:" + SERVER.port();
    }

    /** A valid token for user {@code subject}, signed by the key in the stub JWKS. */
    public static String token(String subject) {
        Instant now = Instant.now();
        return token(KEY, ISSUER, subject, now, now.plusSeconds(600));
    }

    public static String token(RSAKey key, String issuer, String subject, Instant issuedAt, Instant expiresAt) {
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .subject(subject)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .claim("roles", List.of("PATIENT"))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(key.getKeyID()).build();
        return new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(key)))
                .encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    public static RSAKey key() {
        return KEY;
    }

    public static RSAKey generateKey(String keyId) {
        try {
            return new RSAKeyGenerator(2048).keyID(keyId).keyUse(KeyUse.SIGNATURE).algorithm(JWSAlgorithm.RS256)
                    .generate();
        } catch (JOSEException e) {
            throw new IllegalStateException(e);
        }
    }

    private static DisposableServer start() {
        String jwks = new JWKSet(KEY).toPublicJWKSet().toString();
        return HttpServer.create()
                .port(0)
                .route(routes -> routes
                        .get("/.well-known/jwks.json", (req, res) -> res
                                .header("Content-Type", "application/json")
                                .sendString(Mono.just(jwks)))
                        .route(req -> true, (req, res) -> {
                            Map<String, Object> echo = new LinkedHashMap<>();
                            echo.put("method", req.method().name());
                            echo.put("path", req.uri());
                            echo.put("authorization", req.requestHeaders().get("Authorization"));
                            echo.put("correlationId", req.requestHeaders().get("X-Correlation-Id"));
                            String correlationId = req.requestHeaders().get("X-Correlation-Id");
                            return res.header("Content-Type", "application/json")
                                    // real services echo the ID too; the gateway must not duplicate it
                                    .header("X-Correlation-Id", correlationId == null ? "none" : correlationId)
                                    .sendString(Mono.fromCallable(() -> MAPPER.writeValueAsString(echo)));
                        }))
                .bindNow();
    }
}
