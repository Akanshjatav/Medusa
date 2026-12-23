package com.medusa.core.authentication.dto;

import java.time.Instant;

/** @param passwordChangeRequired the user must choose a new password before doing anything else */
public record LoginResponse(String accessToken, String tokenType, Instant expiresAt, boolean passwordChangeRequired) {
}
