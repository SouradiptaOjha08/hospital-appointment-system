package com.hospital.auth.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import com.nimbusds.jose.proc.SecurityContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import java.security.KeyPair;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;

/**
 * Builds the RS256 signing key and the encoder/decoder around it.
 * <ul>
 *   <li>Private key: only auth-service has it and uses it to SIGN tokens.</li>
 *   <li>Public key: published at /.well-known/jwks.json so the gateway and every service can
 *       VERIFY tokens without sharing a secret (the advantage of RS256 over HS256).</li>
 * </ul>
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtKeyConfig {

    private static final Logger log = LoggerFactory.getLogger(JwtKeyConfig.class);

    @Bean
    public RSAKey rsaKey(JwtProperties properties) throws JOSEException {
        KeyPair keyPair;
        if (properties.privateKeyLocation() != null) {
            keyPair = RsaKeys.load(properties.privateKeyLocation());
            log.info("Loaded JWT signing key from {}", properties.privateKeyLocation());
        } else if (properties.requireConfiguredKey()) {
            throw new IllegalStateException(
                    "hospital.jwt.private-key-location must be set in this profile (all replicas need the same key)");
        } else {
            keyPair = RsaKeys.generate();
            log.warn("No JWT key configured: generated a temporary RSA key. Tokens become invalid on restart.");
        }

        RSAKey.Builder builder = new RSAKey.Builder((RSAPublicKey) keyPair.getPublic())
                .privateKey((RSAPrivateKey) keyPair.getPrivate())
                .keyUse(KeyUse.SIGNATURE)
                .algorithm(JWSAlgorithm.RS256);
        if (properties.keyId() != null && !properties.keyId().isBlank()) {
            builder.keyID(properties.keyId());
        } else {
            builder.keyIDFromThumbprint();
        }
        return builder.build();
    }

    @Bean
    public JwtEncoder jwtEncoder(RSAKey rsaKey) {
        return new NimbusJwtEncoder(new ImmutableJWKSet<SecurityContext>(new JWKSet(rsaKey)));
    }

    /** auth-service validates its own tokens (for /me and the admin endpoints) with the public key. */
    @Bean
    public JwtDecoder jwtDecoder(RSAKey rsaKey, JwtProperties properties) throws JOSEException {
        NimbusJwtDecoder decoder = NimbusJwtDecoder.withPublicKey(rsaKey.toRSAPublicKey()).build();
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
                JwtValidators.createDefaultWithIssuer(properties.issuer()));
        decoder.setJwtValidator(validator);
        return decoder;
    }
}
