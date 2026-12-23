package com.medusa.core.bootstrap;

import com.medusa.core.authorization.repository.RoleRepository;
import com.medusa.core.authorization.service.PlatformRoleSynchronizer;
import com.medusa.core.organizations.entity.Organization;
import com.medusa.core.organizations.repository.OrganizationRepository;
import com.medusa.core.users.entity.User;
import com.medusa.core.users.entity.UserOrganization;
import com.medusa.core.users.entity.UserRole;
import com.medusa.core.users.repository.UserOrganizationRepository;
import com.medusa.core.users.repository.UserRepository;
import com.medusa.core.users.repository.UserRoleRepository;
import com.medusa.core.users.service.Passwords;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Creates the first administrator outside the {@code dev} profile, from {@code medusa.initial-admin},
 * when the installation has no users at all (decision 56). The password comes from a file, so it is
 * not in the environment or the command line, and must be replaced at the first login. Startup
 * stops with a clear message when the settings are incomplete. Runs after {@link PlatformRoleSynchronizer}.
 */
@Component
@Profile("!dev")
class InitialAdministrator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InitialAdministrator.class);

    private final InitialAdministratorProperties properties;
    private final OrganizationRepository organizations;
    private final UserRepository users;
    private final UserOrganizationRepository memberships;
    private final RoleRepository roles;
    private final UserRoleRepository userRoles;
    private final PasswordEncoder passwordEncoder;

    InitialAdministrator(
            InitialAdministratorProperties properties,
            OrganizationRepository organizations,
            UserRepository users,
            UserOrganizationRepository memberships,
            RoleRepository roles,
            UserRoleRepository userRoles,
            PasswordEncoder passwordEncoder) {
        this.properties = properties;
        this.organizations = organizations;
        this.users = users;
        this.memberships = memberships;
        this.roles = roles;
        this.userRoles = userRoles;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (properties.username().isBlank()) {
            return;
        }
        if (users.count() > 0) {
            log.warn("medusa.initial-admin is set but users already exist, so it is ignored. Remove the setting.");
            return;
        }
        if (properties.email().isBlank() || properties.passwordFile().isBlank()) {
            throw new IllegalStateException(
                    "medusa.initial-admin needs email and password-file as well as username.");
        }
        String password = readPassword(Path.of(properties.passwordFile()));
        Organization organization = organizations.findByCode(properties.organizationCode())
                .orElseGet(() -> organizations.save(new Organization(properties.organizationCode(),
                        properties.organizationName(), ZoneId.of(properties.organizationTimeZone()))));
        User administrator = users.save(new User(properties.username(), properties.email(), "-"));
        administrator.changePassword(passwordEncoder.encode(password), true, Instant.now());
        memberships.save(new UserOrganization(administrator, organization));
        userRoles.save(new UserRole(
                administrator, roles.findByCode(PlatformRoleSynchronizer.ADMINISTRATOR_ROLE).orElseThrow()));
        log.warn("Created the first administrator '{}', who must choose a new password at the first login. "
                + "Remove medusa.initial-admin and the password file now.", administrator.getUsername());
    }

    private static String readPassword(Path file) {
        String password;
        try {
            password = Files.readAllLines(file, StandardCharsets.UTF_8).stream().findFirst().orElse("").strip();
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read medusa.initial-admin.password-file " + file + ".", e);
        }
        if (password.length() < 12 || password.length() > 72) {
            throw new IllegalStateException(
                    "The first line of medusa.initial-admin.password-file must be a password of 12 to 72 characters.");
        }
        Passwords.requireEncodable(password);
        return password;
    }
}
