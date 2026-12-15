package com.medusa.core.users.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateUserRequest(
        @NotNull
        @Pattern(
                regexp = "[A-Za-z0-9._-]{3,100}",
                message = "must be 3 to 100 letters, digits, dots, hyphens or underscores")
        String username,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(min = 12, max = 72) String password) {

    /** Keeps the password out of logs. */
    @Override
    public String toString() {
        return "CreateUserRequest[username=" + username + "]";
    }
}
