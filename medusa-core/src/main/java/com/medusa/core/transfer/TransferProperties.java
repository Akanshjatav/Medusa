package com.medusa.core.transfer;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Moving configuration between installations (decision 34).
 *
 * @param key shared by the installations that exchange configuration, from
 *     {@code MEDUSA_TRANSFER_KEY}; at least 32 characters. Packages are signed with it, and an
 *     installation only imports packages signed with its own key. Without it, export and import
 *     are off.
 */
@ConfigurationProperties("medusa.transfer")
public record TransferProperties(String key) {

    static final int MIN_KEY_LENGTH = 32;

    public boolean enabled() {
        return key != null && key.length() >= MIN_KEY_LENGTH;
    }
}
