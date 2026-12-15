package com.medusa.core.instance;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Identity of this MEDUSA instance. One instance serves one client, and the same build is deployed
 * many times, so both values come from the environment. Startup fails if either is missing.
 *
 * @param id stable lowercase slug, from {@code MEDUSA_INSTANCE_ID}
 * @param publicBaseUrl URL clients use to reach this instance, from {@code MEDUSA_PUBLIC_BASE_URL}
 */
@Validated
@ConfigurationProperties("medusa.instance")
public record InstanceProperties(
        @NotNull(message = "is required: set MEDUSA_INSTANCE_ID")
        @Pattern(
                regexp = "[a-z0-9]+(-[a-z0-9]+)*",
                message = "must be a lowercase slug such as acme or acme-test")
        String id,
        @NotNull(message = "is required: set MEDUSA_PUBLIC_BASE_URL")
        URI publicBaseUrl) {
}
