package com.medusa.core.authentication.controller;

import com.medusa.core.authentication.dto.CurrentUserResponse;
import com.medusa.core.authentication.dto.LoginRequest;
import com.medusa.core.authentication.dto.LoginResponse;
import com.medusa.core.authentication.dto.PasswordChangeRequest;
import com.medusa.core.authentication.service.CurrentUserService;
import com.medusa.core.authentication.service.LoginService;
import com.medusa.core.authentication.service.PasswordChangeService;
import com.medusa.core.security.CurrentUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
class AuthController {

    private final LoginService loginService;
    private final CurrentUserService currentUserService;
    private final PasswordChangeService passwords;

    AuthController(LoginService loginService, CurrentUserService currentUserService,
            PasswordChangeService passwords) {
        this.loginService = loginService;
        this.currentUserService = currentUserService;
        this.passwords = passwords;
    }

    /**
     * The address is the connection's. Behind a trusted proxy, set {@code server.forward-headers-strategy}
     * so it is the caller's (decision 56).
     */
    @PostMapping("/login")
    LoginResponse login(@Valid @RequestBody LoginRequest request, HttpServletRequest http) {
        LoginService.Login login = loginService.login(request.username(), request.password(), http.getRemoteAddr());
        Jwt token = login.token();
        return new LoginResponse(token.getTokenValue(), "Bearer", token.getExpiresAt(), login.passwordChangeRequired());
    }

    /** Changes your own password. Other tokens of yours stop working; use the one returned. */
    @PostMapping("/password")
    LoginResponse changePassword(@AuthenticationPrincipal CurrentUser currentUser,
            @Valid @RequestBody PasswordChangeRequest request) {
        Jwt token = passwords.change(currentUser, request.currentPassword(), request.newPassword());
        return new LoginResponse(token.getTokenValue(), "Bearer", token.getExpiresAt(), false);
    }

    /**
     * Does nothing on the server: tokens are stateless, so logging out means the client deletes its
     * token. A copy of the token would still work until it expires.
     */
    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void logout() {
    }

    @GetMapping("/me")
    CurrentUserResponse me(@AuthenticationPrincipal CurrentUser currentUser) {
        return currentUserService.describe(currentUser);
    }
}
