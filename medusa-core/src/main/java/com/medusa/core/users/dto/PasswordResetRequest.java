package com.medusa.core.users.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A temporary password, which the user must replace at the next login. */
public record PasswordResetRequest(@NotBlank @Size(min = 12, max = 72) String temporaryPassword) {

    /** Keeps the password out of logs. */
    @Override
    public String toString() {
        return "PasswordResetRequest[]";
    }
}
