package com.medusa.core.authentication.service;

import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authentication.jwt.AccessTokenIssuer;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.users.entity.User;
import com.medusa.core.users.repository.UserRepository;
import com.medusa.core.users.service.Passwords;
import java.time.Clock;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * People change their own password (decision 56). Every other token of theirs stops working; the
 * caller gets a new one. A wrong current password counts as a failed login.
 */
@Service
public class PasswordChangeService {

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer tokens;
    private final LoginAttempts attempts;
    private final AuditService audit;
    private final Clock clock;
    private final TransactionTemplate transactions;

    PasswordChangeService(UserRepository users, PasswordEncoder passwordEncoder, AccessTokenIssuer tokens,
            LoginAttempts attempts, AuditService audit, Clock clock, PlatformTransactionManager transactions) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.attempts = attempts;
        this.audit = audit;
        this.clock = clock;
        this.transactions = new TransactionTemplate(transactions);
    }

    /** Not transactional as a whole, so a counted failure is kept when the change is refused. */
    public Jwt change(CurrentUser caller, String currentPassword, String newPassword) {
        Passwords.requireEncodable(newPassword);
        User user = users.findById(caller.id()).orElseThrow();
        if (user.isLocked(clock.instant())) {
            throw new ApiException(HttpStatus.CONFLICT, "ACCOUNT_LOCKED",
                    "Too many wrong passwords. Try again after " + user.getLockedUntil() + ".");
        }
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            attempts.failed(user.getId());
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "WRONG_PASSWORD",
                    "The current password is incorrect.");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "SAME_PASSWORD",
                    "Choose a password different from the current one.");
        }
        String hash = passwordEncoder.encode(newPassword);
        transactions.executeWithoutResult(status -> {
            users.lockById(caller.id()).orElseThrow().changePassword(hash, false, clock.instant());
            users.flush();
            audit.record("user.password-changed", caller.id(), caller.organizationId(), "user:" + caller.id(), null);
        });
        return tokens.issue(caller.id());
    }
}
