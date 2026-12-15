package com.medusa.core.authentication.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.medusa.core.instance.InstanceProperties;
import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.RSAKey;
import java.net.URI;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;

class InstanceTokenTest {

    private static final InstanceProperties ACME =
            new InstanceProperties("acme", URI.create("https://acme.medusa.example"));
    private static final InstanceProperties GLOBEX =
            new InstanceProperties("globex", URI.create("https://globex.medusa.example"));

    private final RSAKey key = load(pem(2048));
    private final UUID userId = UUID.randomUUID();

    @Test
    void acceptsItsOwnTokens() throws JOSEException {
        Jwt token = decoder(key, ACME).decode(issue(key, ACME, Duration.ofMinutes(15)));

        assertThat(token.getSubject()).isEqualTo(userId.toString());
        assertThat(token.getAudience()).containsExactly("acme");
        assertThat(token.getIssuer()).hasToString("https://acme.medusa.example");
        assertThat(token.getHeaders()).containsEntry("alg", "RS256").containsEntry("kid", key.getKeyID());
    }

    @Test
    void rejectsTokensSignedWithAnotherInstancesKey() {
        assertRejected(issue(load(pem(2048)), ACME, Duration.ofMinutes(15)), "signature");
    }

    @Test
    void rejectsAnotherIssuerEvenWhenTheSignatureVerifies() {
        InstanceProperties sameId = new InstanceProperties("acme", GLOBEX.publicBaseUrl());
        assertRejected(issue(key, sameId, Duration.ofMinutes(15)), "iss");
    }

    @Test
    void rejectsAnotherAudienceEvenWhenTheSignatureVerifies() {
        InstanceProperties sameUrl = new InstanceProperties("globex", ACME.publicBaseUrl());
        assertRejected(issue(key, sameUrl, Duration.ofMinutes(15)), "aud");
    }

    @Test
    void rejectsExpiredTokens() throws InterruptedException {
        String token = issue(key, ACME, Duration.ofSeconds(1));
        Thread.sleep(1100);
        assertRejected(token, "expired");
    }

    @Test
    void requiresAKeyOutsideDevelopment() {
        assertThatThrownBy(() -> SigningKeyLoader.load(properties("", Duration.ofMinutes(15)), false))
                .hasMessageContaining("MEDUSA_JWT_PRIVATE_KEY");
        assertThat(SigningKeyLoader.load(properties("", Duration.ofMinutes(15)), true).isPrivate()).isTrue();
    }

    @Test
    void refusesWeakOrMalformedKeysWithoutRevealingThem() {
        assertThatThrownBy(() -> load(pem(1024))).hasMessageContaining("2048").hasNoCause();
        assertThatThrownBy(() -> load("not-a-key")).hasMessageNotContaining("not-a-key").hasNoCause();
    }

    private void assertRejected(String token, String reason) {
        assertThatThrownBy(() -> decoder(key, ACME).decode(token))
                .isInstanceOf(JwtException.class)
                .hasMessageContaining(reason);
    }

    private String issue(RSAKey signingKey, InstanceProperties instance, Duration lifetime) {
        return new AccessTokenIssuer(
                new JwtConfiguration().jwtEncoder(signingKey), instance, properties("", lifetime))
                .issue(userId).getTokenValue();
    }

    private static JwtDecoder decoder(RSAKey signingKey, InstanceProperties instance) throws JOSEException {
        return new JwtConfiguration().jwtDecoder(signingKey, instance);
    }

    private static RSAKey load(String pem) {
        return SigningKeyLoader.load(properties(pem, Duration.ofMinutes(15)), false);
    }

    private static JwtProperties properties(String pem, Duration lifetime) {
        return new JwtProperties(pem, "", lifetime);
    }

    private static String pem(int bits) {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(bits);
            return "-----BEGIN PRIVATE KEY-----\n"
                    + Base64.getMimeEncoder().encodeToString(generator.generateKeyPair().getPrivate().getEncoded())
                    + "\n-----END PRIVATE KEY-----\n";
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
