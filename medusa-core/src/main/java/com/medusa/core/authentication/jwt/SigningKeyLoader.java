package com.medusa.core.authentication.jwt;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.jwk.KeyUse;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateCrtKey;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.RSAPublicKeySpec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.converter.RsaKeyConverters;

/** Loads the RSA key that is unique to this instance. Error messages never contain key material. */
final class SigningKeyLoader {

    private static final Logger log = LoggerFactory.getLogger(SigningKeyLoader.class);
    private static final int MINIMUM_BITS = 2048;

    private SigningKeyLoader() {
    }

    static RSAKey load(JwtProperties properties, boolean generateWhenMissing) {
        if (!properties.privateKey().isBlank()) {
            return parse(properties.privateKey(), "MEDUSA_JWT_PRIVATE_KEY");
        }
        if (!properties.privateKeyFile().isBlank()) {
            return parse(read(properties.privateKeyFile()), "MEDUSA_JWT_PRIVATE_KEY_FILE");
        }
        if (generateWhenMissing) {
            log.warn("Generated a throwaway signing key. Tokens stop working when the application restarts.");
            return generate();
        }
        throw new IllegalStateException(
                "No signing key: set MEDUSA_JWT_PRIVATE_KEY or MEDUSA_JWT_PRIVATE_KEY_FILE");
    }

    private static String read(String file) {
        try {
            return Files.readString(Path.of(file));
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read the file in MEDUSA_JWT_PRIVATE_KEY_FILE", exception);
        }
    }

    private static RSAKey parse(String pem, String source) {
        try {
            RSAPrivateKey privateKey = RsaKeyConverters.pkcs8()
                    .convert(new ByteArrayInputStream(pem.strip().getBytes(StandardCharsets.UTF_8)));
            if (!(privateKey instanceof RSAPrivateCrtKey key) || key.getModulus().bitLength() < MINIMUM_BITS) {
                throw new IllegalArgumentException("unsupported key");
            }
            RSAPublicKey publicKey = (RSAPublicKey) KeyFactory.getInstance("RSA")
                    .generatePublic(new RSAPublicKeySpec(key.getModulus(), key.getPublicExponent()));
            return new RSAKey.Builder(publicKey)
                    .privateKey(key)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .keyIDFromThumbprint()
                    .build();
        } catch (IllegalArgumentException | GeneralSecurityException | JOSEException exception) {
            // The cause is left out on purpose: it could quote part of the key.
            throw new IllegalStateException(source + " must hold an RSA private key of at least "
                    + MINIMUM_BITS + " bits, in PKCS#8 PEM format (BEGIN PRIVATE KEY)");
        }
    }

    private static RSAKey generate() {
        try {
            return new RSAKeyGenerator(MINIMUM_BITS)
                    .keyUse(KeyUse.SIGNATURE)
                    .algorithm(JWSAlgorithm.RS256)
                    .keyIDFromThumbprint(true)
                    .generate();
        } catch (JOSEException exception) {
            throw new IllegalStateException("Cannot generate a signing key", exception);
        }
    }
}
