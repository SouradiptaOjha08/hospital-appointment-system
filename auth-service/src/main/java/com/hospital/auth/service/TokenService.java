package com.hospital.auth.service;

import com.hospital.auth.dto.TokenResponse;
import com.hospital.auth.security.JwtProperties;
import com.hospital.auth.security.UserPrincipal;
import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Issues RS256-signed access tokens.
 * Claims: iss, sub (user id), iat, exp, jti (unique token id), username, roles.
 * "kid" in the header tells verifiers which JWKS key to use (makes key rotation possible).
 */
@Service
public class TokenService {

    private final JwtEncoder jwtEncoder;
    private final JwtProperties properties;
    private final RSAKey rsaKey;
    private final Clock clock;

    public TokenService(JwtEncoder jwtEncoder, JwtProperties properties, RSAKey rsaKey, Clock clock) {
        this.jwtEncoder = jwtEncoder;
        this.properties = properties;
        this.rsaKey = rsaKey;
        this.clock = clock;
    }

    public TokenResponse issue(UserPrincipal user) {
        Instant now = clock.instant();
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(properties.issuer())
                .subject(String.valueOf(user.id()))
                .issuedAt(now)
                .expiresAt(now.plus(properties.ttl()))
                .id(UUID.randomUUID().toString())
                .claim("username", user.username())
                .claim("roles", List.of(user.role().name()))
                .build();
        JwsHeader header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(rsaKey.getKeyID()).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new TokenResponse(token, "Bearer", properties.ttl().toSeconds(), user.role().name());
    }
}
