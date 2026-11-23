package com.hospital.auth.security;

import org.springframework.core.io.Resource;
import org.springframework.security.converter.RsaKeyConverters;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;

/** Small helpers to load or generate the RSA key pair used to sign JWTs. */
final class RsaKeys {

    private static final int KEY_SIZE_BITS = 2048;

    private RsaKeys() {
    }

    /** Generates a fresh 2048-bit RSA key pair (used when no key file is configured). */
    static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(KEY_SIZE_BITS);
            return generator.generateKeyPair();
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Cannot generate RSA key pair", e);
        }
    }

    /**
     * Loads a "-----BEGIN PRIVATE KEY-----" (PKCS#8) PEM file and derives the public key from it,
     * so the Secret only has to hold ONE file. An RSA private key in CRT form carries the modulus
     * and public exponent, which is all the public key consists of.
     */
    static KeyPair load(Resource pem) {
        try (InputStream in = pem.getInputStream()) {
            RSAPrivateKey privateKey = RsaKeyConverters.pkcs8().convert(in);
            if (!(privateKey instanceof RSAPrivateCrtKey crt)) {
                throw new IllegalStateException("RSA private key must be in CRT form (standard PKCS#8)");
            }
            RSAPublicKeySpec spec = new RSAPublicKeySpec(crt.getModulus(), crt.getPublicExponent());
            RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(spec);
            return new KeyPair(publicKey, privateKey);
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot read JWT private key from " + pem, e);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("Invalid JWT private key in " + pem, e);
        }
    }
}
