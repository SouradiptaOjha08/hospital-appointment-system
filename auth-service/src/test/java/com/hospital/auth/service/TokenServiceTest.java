package com.hospital.auth.service;

import com.hospital.auth.dto.TokenResponse;
import com.hospital.auth.entity.Role;
import com.hospital.auth.security.JwtKeyConfig;
import com.hospital.auth.security.JwtProperties;
import com.hospital.auth.security.UserPrincipal;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

class TokenServiceTest {

    @Test
    void issuesSignedTokenWithExpectedClaims() throws Exception {
        JwtKeyConfig config = new JwtKeyConfig();
        JwtProperties properties = new JwtProperties("hospital-auth", Duration.ofMinutes(30), null, null, false);
        RSAKey rsaKey = config.rsaKey(properties);
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        TokenService service = new TokenService(config.jwtEncoder(rsaKey), properties, rsaKey,
                Clock.fixed(now, ZoneOffset.UTC));

        TokenResponse response = service.issue(new UserPrincipal(42L, "priya", "hash", Role.PATIENT, true));

        JwtDecoder decoder = config.jwtDecoder(rsaKey, properties);
        Jwt jwt = decoder.decode(response.accessToken());
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(1800);
        assertThat(response.role()).isEqualTo("PATIENT");
        assertThat(jwt.getSubject()).isEqualTo("42");
        assertThat(jwt.getClaimAsString("iss")).isEqualTo("hospital-auth");
        assertThat(jwt.getClaimAsString("username")).isEqualTo("priya");
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly("PATIENT");
        assertThat(jwt.getIssuedAt()).isEqualTo(now);
        assertThat(jwt.getExpiresAt()).isEqualTo(now.plus(Duration.ofMinutes(30)));
        assertThat(jwt.getId()).isNotBlank();
        assertThat(jwt.getHeaders()).containsEntry("kid", rsaKey.getKeyID());
        assertThat(jwt.getHeaders().get("alg").toString()).isEqualTo("RS256");
    }
}
