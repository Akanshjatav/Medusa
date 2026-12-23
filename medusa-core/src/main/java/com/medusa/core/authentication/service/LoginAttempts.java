package com.medusa.core.authentication.service;

import com.medusa.core.audit.service.AuditService;
import com.medusa.core.users.entity.User;
import com.medusa.core.users.repository.UserRepository;
import java.time.Clock;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Counts wrong passwords on the account, each under the user's row lock, in its own transaction. */
@Component
class LoginAttempts {

    static final String LOCKED = "auth.account.locked";

    private final UserRepository users;
    private final LoginLimits limits;
    private final AuditService audit;
    private final Clock clock;

    LoginAttempts(UserRepository users, LoginLimits limits, AuditService audit, Clock clock) {
        this.users = users;
        this.limits = limits;
        this.audit = audit;
        this.clock = clock;
    }

    /** @return false when the account is locked, so the password is not even judged */
    @Transactional
    public boolean failed(UUID userId) {
        User user = users.lockById(userId).orElseThrow();
        if (user.isLocked(clock.instant())) {
            return false;
        }
        if (user.failedLogin(clock.instant(), limits.failures(), limits.firstLock(), limits.longestLock())) {
            audit.record(LOCKED, null, null, "user:" + userId, "until " + user.getLockedUntil());
        }
        return true;
    }

    @Transactional
    public void succeeded(UUID userId) {
        User user = users.lockById(userId).orElseThrow();
        if (user.getFailedLogins() > 0 || user.getLockedUntil() != null) {
            user.unlock();
        }
    }
}
