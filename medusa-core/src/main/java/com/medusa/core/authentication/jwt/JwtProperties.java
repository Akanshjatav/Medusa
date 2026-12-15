package com.medusa.core.authentication.jwt;

import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Access token settings.
 *
 * @param privateKey PKCS#8 PEM text of this instance's RSA key
 * @param privateKeyFile path of a file holding that text; used when {@code privateKey} is empty
 * @param accessTokenLifetime how long an access token stays valid
 */
@Validated
@ConfigurationProperties("medusa.security.jwt")
record JwtProperties(
        @DefaultValue("") String privateKey,
        @DefaultValue("") String privateKeyFile,
        @DefaultValue("15m") @NotNull @DurationMin(seconds = 1) Duration accessTokenLifetime) {

    /** Keeps the key out of logs. */
    @Override
    public String toString() {
        return "JwtProperties[accessTokenLifetime=" + accessTokenLifetime + "]";
    }
}
