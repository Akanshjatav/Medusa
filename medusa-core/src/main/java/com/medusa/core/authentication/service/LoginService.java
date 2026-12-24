package com.medusa.core.authentication.service;

import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authentication.jwt.AccessTokenIssuer;
import com.medusa.core.organizations.entity.Organization;
import com.medusa.core.users.entity.User;
import com.medusa.core.users.repository.UserOrganizationRepository;
import com.medusa.core.users.repository.UserRepository;
import io.micrometer.core.instrument.Metrics;
import java.time.Clock;
import java.util.Optional;
import java.util.UUID;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;

/**
 * Checks credentials and issues access tokens. Every failure looks the same to the caller; the
 * audit record holds the reason. Deliberately not transactional, so that the audit record of a
 * failed login is kept.
 */
@Service
public class LoginService {

    private static final String SUCCEEDED = "auth.login.succeeded";
    private static final String FAILED = "auth.login.failed";

    private final UserRepository users;
    private final UserOrganizationRepository memberships;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenIssuer tokens;
    private final AuditService audit;
    private final LoginAttempts attempts;
    private final AddressThrottle throttle;
    private final Clock clock;
    private final String unknownUserHash;

    LoginService(
            UserRepository users,
            UserOrganizationRepository memberships,
            PasswordEncoder passwordEncoder,
            AccessTokenIssuer tokens,
            AuditService audit,
            LoginAttempts attempts,
            AddressThrottle throttle,
            Clock clock) {
        this.users = users;
        this.memberships = memberships;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.audit = audit;
        this.attempts = attempts;
        this.throttle = throttle;
        this.clock = clock;
        this.unknownUserHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * Logs in, or fails in the same way for every reason (decision 56): a locked account gets the
     * same answer as a wrong password, so answers do not tell which usernames exist.
     *
     * @param address the caller's network address, for the per-address limit
     */
    public Login login(String username, String password, String address) {
        throttle.check(address);
        Optional<User> found = users.findByUsername(User.normalize(username));
        // Always compare against a hash, so response time does not reveal which usernames exist.
        boolean passwordMatches = passwordEncoder.matches(
                password, found.map(User::getPasswordHash).orElse(unknownUserHash));

        if (found.isEmpty()) {
            // The name is not recorded: people sometimes type their password into the wrong field.
            throw reject(null, "unknown username", address);
        }
        User user = found.get();
        if (user.isLocked(clock.instant())) {
            throw reject(user, "account is locked", address);
        }
        if (!passwordMatches) {
            throw reject(user, attempts.failed(user.getId()) ? "wrong password" : "account is locked", address);
        }
        if (!user.isActive()) {
            throw reject(user, "user is inactive", address);
        }
        Organization organization = memberships.findActiveOrganizations(user.getId()).stream()
                .findFirst()
                .orElseThrow(() -> reject(user, "no active organization", address));

        attempts.succeeded(user.getId());
        Jwt token = tokens.issue(user.getId());
        audit.record(SUCCEEDED, user.getId(), organization.getId(), target(user), null);
        return new Login(token, user.isMustChangePassword());
    }

    /** @param passwordChangeRequired the user must choose a new password before anything else */
    public record Login(Jwt token, boolean passwordChangeRequired) {
    }

    private BadCredentialsException reject(User user, String reason, String address) {
        throttle.failed(address);
        audit.record(FAILED, null, null, user == null ? null : target(user), reason);
        // The application's registry is added to the global one, so this shows in the metrics.
        Metrics.counter("medusa.logins.failed", "reason", reason.replace(' ', '-')).increment();
        return new BadCredentialsException("Login rejected");
    }

    private static String target(User user) {
        return "user:" + user.getId();
    }
}
