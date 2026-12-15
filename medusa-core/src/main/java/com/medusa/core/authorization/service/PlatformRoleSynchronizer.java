package com.medusa.core.authorization.service;

import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.authorization.entity.Role;
import com.medusa.core.authorization.repository.RoleRepository;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * At every startup, makes sure the built-in administrator role exists and registers the platform's
 * own permissions. Runs before everything else that registers permissions. Safe to repeat.
 */
@Component
@Order(PlatformRoleSynchronizer.ORDER)
public class PlatformRoleSynchronizer implements ApplicationRunner {

    public static final int ORDER = Ordered.HIGHEST_PRECEDENCE;
    public static final String ADMINISTRATOR_ROLE = "platform-administrator";

    private final RoleRepository roles;
    private final PermissionRegistrar permissions;

    PlatformRoleSynchronizer(RoleRepository roles, PermissionRegistrar permissions) {
        this.roles = roles;
        this.permissions = permissions;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (roles.findByCode(ADMINISTRATOR_ROLE).isEmpty()) {
            roles.save(new Role(ADMINISTRATOR_ROLE, "Platform administrator", "Holds every permission"));
        }
        PlatformPermissions.DESCRIPTIONS.forEach(permissions::register);
    }
}
