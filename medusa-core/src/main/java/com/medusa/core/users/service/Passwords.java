package com.medusa.core.users.service;

import com.medusa.core.common.exception.ApiException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.HttpStatus;

/** Rules every password meets. Request records check 12 to 72 characters; this checks the encoded size. */
public final class Passwords {

    /** BCrypt reads at most 72 bytes; longer passwords would be silently cut. */
    public static final int MAX_BYTES = 72;

    private Passwords() {
    }

    public static void requireEncodable(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new ApiException(
                    HttpStatus.BAD_REQUEST, "PASSWORD_TOO_LONG", "The password is too long once encoded.");
        }
    }
}
