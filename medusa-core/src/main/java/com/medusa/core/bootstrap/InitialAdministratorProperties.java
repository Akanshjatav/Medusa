package com.medusa.core.bootstrap;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The first administrator of an installation outside the {@code dev} profile (decision 56). Only used
 * while there are no users at all; set it for the first start and remove it afterwards.
 *
 * @param username empty to create nobody
 * @param passwordFile path of a file whose first line is the password; it must be replaced at the
 *     first login
 */
@ConfigurationProperties("medusa.initial-admin")
record InitialAdministratorProperties(
        @DefaultValue("") String username,
        @DefaultValue("") String email,
        @DefaultValue("") String passwordFile,
        @DefaultValue("default") String organizationCode,
        @DefaultValue("Default Organization") String organizationName,
        /** IANA ID, such as Asia/Kolkata, used only when the organization is created. */
        @DefaultValue("UTC") String organizationTimeZone) {
}
