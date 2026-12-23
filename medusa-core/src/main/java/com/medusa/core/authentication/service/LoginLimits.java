package com.medusa.core.authentication.service;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * How failed logins are slowed (decision 56).
 *
 * @param failures wrong passwords in a row that lock an account
 * @param firstLock how long the first lock lasts; each further lock before a successful login doubles it
 * @param longestLock the longest lock
 * @param addressFailures failed logins from one network address, on any usernames, that make it wait
 * @param addressWindow the time over which those are counted
 */
@Validated
@ConfigurationProperties("medusa.security.login")
public record LoginLimits(
        @DefaultValue("5") @Min(1) int failures,
        @DefaultValue("15m") @NotNull Duration firstLock,
        @DefaultValue("24h") @NotNull Duration longestLock,
        @DefaultValue("20") @Min(1) int addressFailures,
        @DefaultValue("10m") @NotNull Duration addressWindow) {
}
