package com.hospital.auth.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.core.io.FileSystemResource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.time.Duration;
import java.util.Base64;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JwtKeyConfigTest {

    private final JwtKeyConfig config = new JwtKeyConfig();

    @Test
    void generatesTemporaryKeyWhenNoneConfigured() throws Exception {
        RSAKey key = config.rsaKey(new JwtProperties("hospital-auth", Duration.ofMinutes(60), null, null, false));

        assertThat(key.isPrivate()).isTrue();
        assertThat(key.getAlgorithm()).isEqualTo(JWSAlgorithm.RS256);
        assertThat(key.getKeyID()).isEqualTo(key.computeThumbprint().toString());
    }

    @Test
    void failsFastWhenKeyIsRequiredButMissing() {
        JwtProperties properties = new JwtProperties("hospital-auth", Duration.ofMinutes(60), null, null, true);

        assertThatThrownBy(() -> config.rsaKey(properties))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("private-key-location");
    }

    @Test
    void loadsPkcs8PemAndDerivesThePublicKey(@TempDir Path dir) throws Exception {
        KeyPair original = RsaKeys.generate();
        Path pem = dir.resolve("private.pem");
        Files.writeString(pem, "-----BEGIN PRIVATE KEY-----\n"
                + Base64.getMimeEncoder(64, "\n".getBytes()).encodeToString(original.getPrivate().getEncoded())
                + "\n-----END PRIVATE KEY-----\n");

        RSAKey key = config.rsaKey(new JwtProperties("hospital-auth", Duration.ofMinutes(60),
                new FileSystemResource(pem), "key-2026", true));

        assertThat(key.getKeyID()).isEqualTo("key-2026");
        assertThat(key.toRSAPublicKey()).isEqualTo(original.getPublic());
    }

    @Test
    void rejectsUnreadableKeyFile(@TempDir Path dir) {
        JwtProperties properties = new JwtProperties("hospital-auth", Duration.ofMinutes(60),
                new FileSystemResource(dir.resolve("missing.pem")), null, true);

        assertThatThrownBy(() -> config.rsaKey(properties)).hasMessageContaining("Cannot read JWT private key");
    }
}
