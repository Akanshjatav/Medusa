package com.medusa.core.authentication.service;

import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authentication.jwt.AccessTokenIssuer;
import com.medusa.core.organizations.entity.Organization;
import com.medusa.core.users.entity.User;
import com.medusa.core.users.repository.UserOrganizationRepository;
import com.medusa.core.users.repository.UserRepository;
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
    private final String unknownUserHash;

    LoginService(
            UserRepository users,
            UserOrganizationRepository memberships,
            PasswordEncoder passwordEncoder,
            AccessTokenIssuer tokens,
            AuditService audit) {
        this.users = users;
        this.memberships = memberships;
        this.passwordEncoder = passwordEncoder;
        this.tokens = tokens;
        this.audit = audit;
        this.unknownUserHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    public Jwt login(String username, String password) {
        Optional<User> found = users.findByUsername(User.normalize(username));
        // Always compare against a hash, so response time does not reveal which usernames exist.
        boolean passwordMatches = passwordEncoder.matches(
                password, found.map(User::getPasswordHash).orElse(unknownUserHash));

        if (found.isEmpty()) {
            // The name is not recorded: people sometimes type their password into the wrong field.
            throw reject(null, "unknown username");
        }
        User user = found.get();
        if (!passwordMatches) {
            throw reject(user, "wrong password");
        }
        if (!user.isActive()) {
            throw reject(user, "user is inactive");
        }
        Organization organization = memberships.findActiveOrganizations(user.getId()).stream()
                .findFirst()
                .orElseThrow(() -> reject(user, "no active organization"));

        Jwt token = tokens.issue(user.getId());
        audit.record(SUCCEEDED, user.getId(), organization.getId(), target(user), null);
        return token;
    }

    private BadCredentialsException reject(User user, String reason) {
        audit.record(FAILED, null, null, user == null ? null : target(user), reason);
        return new BadCredentialsException("Login rejected");
    }

    private static String target(User user) {
        return "user:" + user.getId();
    }
}
