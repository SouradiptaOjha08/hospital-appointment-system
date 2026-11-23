package com.hospital.auth.controller;

import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * JSON Web Key Set: the PUBLIC half of the signing key. The gateway and the other services
 * download this (and cache it) to verify token signatures. toPublicJWKSet() strips the private parts.
 */
@RestController
@Tag(name = "Keys", description = "Public keys for verifying tokens")
public class JwksController {

    private final JWKSet publicKeys;

    public JwksController(RSAKey rsaKey) {
        this.publicKeys = new JWKSet(rsaKey).toPublicJWKSet();
    }

    @GetMapping("/.well-known/jwks.json")
    @SecurityRequirements
    @Operation(summary = "JSON Web Key Set (public signing keys)")
    public Map<String, Object> jwks() {
        return publicKeys.toJSONObject();
    }
}
