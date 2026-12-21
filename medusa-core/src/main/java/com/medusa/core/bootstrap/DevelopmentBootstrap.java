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
 * Creates the default organization and a local administrator, in the {@code dev} profile only. If
 * the administrator already exists, nothing is changed. Runs after {@link PlatformRoleSynchronizer}.
 */
@Component
@Profile("dev")
class DevelopmentBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevelopmentBootstrap.class);

    private final DevelopmentBootstrapProperties properties;
    private final OrganizationRepository organizations;
    private final UserRepository users;
    private final UserOrganizationRepository memberships;
    private final RoleRepository roles;
    private final UserRoleRepository userRoles;
    private final PasswordEncoder passwordEncoder;

    DevelopmentBootstrap(
            DevelopmentBootstrapProperties properties,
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
        if (users.findByUsername(User.normalize(properties.adminUsername())).isPresent()) {
            return;
        }
        Organization organization = organizations.findByCode(properties.organizationCode())
                .orElseGet(() -> organizations.save(
                        new Organization(properties.organizationCode(), properties.organizationName(),
                                ZoneId.of(properties.organizationTimeZone()))));
        User administrator = users.save(new User(
                properties.adminUsername(),
                properties.adminEmail(),
                passwordEncoder.encode(properties.adminPassword())));
        memberships.save(new UserOrganization(administrator, organization));
        userRoles.save(new UserRole(
                administrator, roles.findByCode(PlatformRoleSynchronizer.ADMINISTRATOR_ROLE).orElseThrow()));
        log.warn("Created development administrator '{}'. Never use the dev profile outside local development.",
                administrator.getUsername());
    }
}
