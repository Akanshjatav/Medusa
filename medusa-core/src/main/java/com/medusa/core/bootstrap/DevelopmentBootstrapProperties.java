package com.medusa.core.bootstrap;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.context.annotation.Profile;
import org.springframework.validation.annotation.Validated;

/** Local administrator and organization, set in {@code application-dev.yml}. */
@Validated
@Profile("dev")
@ConfigurationProperties("medusa.development")
record DevelopmentBootstrapProperties(
        @NotBlank String organizationCode,
        @NotBlank String organizationName,
        @NotBlank String adminUsername,
        @NotBlank @Email String adminEmail,
        @NotBlank String adminPassword,
        /** IANA ID, such as Asia/Kolkata, used only when the organization is created. */
        @DefaultValue("UTC") @NotBlank String organizationTimeZone) {

    /** Keeps the password out of logs. */
    @Override
    public String toString() {
        return "DevelopmentBootstrapProperties[adminUsername=" + adminUsername + "]";
    }
}
