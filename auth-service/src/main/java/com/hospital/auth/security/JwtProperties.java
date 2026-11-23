package com.hospital.auth.security;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.io.Resource;

import java.time.Duration;

/**
 * Settings under {@code hospital.jwt.*}.
 *
 * @param issuer               value of the "iss" claim; every resource server checks it
 * @param ttl                  access-token lifetime
 * @param privateKeyLocation   PKCS#8 PEM file with the RSA private key (e.g. a mounted Kubernetes Secret).
 *                             When absent, a throw-away key is generated at startup (local/test only).
 * @param keyId                "kid" header value; defaults to the key's RFC 7638 thumbprint
 * @param requireConfiguredKey fail at startup if no key file is given (true in docker/k8s, so all
 *                             replicas sign with the same key)
 */
@ConfigurationProperties("hospital.jwt")
public record JwtProperties(
        @DefaultValue("hospital-auth") String issuer,
        @DefaultValue("60m") Duration ttl,
        Resource privateKeyLocation,
        String keyId,
        boolean requireConfiguredKey) {
}
