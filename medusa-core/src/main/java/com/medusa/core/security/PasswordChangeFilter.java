package com.medusa.core.security;

import com.medusa.core.common.exception.ApiException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;

/**
 * Lets a user with a temporary password do nothing but see who they are, change the password and log
 * out (decision 56). Everything else is refused with 403 {@code PASSWORD_CHANGE_REQUIRED}.
 */
public class PasswordChangeFilter extends OncePerRequestFilter {

    /** The authority such a user holds instead of their permissions. */
    public static final String AUTHORITY = "PASSWORD_CHANGE_REQUIRED";

    private static final Set<String> ALLOWED = Set.of(
            "GET /api/v1/auth/me", "POST /api/v1/auth/password", "POST /api/v1/auth/logout");

    private final HandlerExceptionResolver errors;

    PasswordChangeFilter(HandlerExceptionResolver errors) {
        this.errors = errors;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean mustChange = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> AUTHORITY.equals(authority.getAuthority()));
        String path = request.getRequestURI().substring(request.getContextPath().length());
        if (mustChange && !ALLOWED.contains(request.getMethod() + " " + path)) {
            errors.resolveException(request, response, null, new ApiException(HttpStatus.FORBIDDEN,
                    "PASSWORD_CHANGE_REQUIRED", "Choose a new password before you go on."));
            return;
        }
        chain.doFilter(request, response);
    }
}
