package com.medusa.core.authentication.service;

import com.medusa.core.authentication.dto.CurrentUserResponse;
import com.medusa.core.organizations.entity.Organization;
import com.medusa.core.organizations.repository.OrganizationRepository;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.users.entity.User;
import com.medusa.core.users.repository.UserRepository;
import com.medusa.core.users.repository.UserRoleRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CurrentUserService {

    private final UserRepository users;
    private final OrganizationRepository organizations;
    private final UserRoleRepository userRoles;

    CurrentUserService(
            UserRepository users,
            OrganizationRepository organizations,
            UserRoleRepository userRoles) {
        this.users = users;
        this.organizations = organizations;
        this.userRoles = userRoles;
    }

    @Transactional(readOnly = true)
    public CurrentUserResponse describe(CurrentUser currentUser) {
        User user = users.findById(currentUser.id()).orElseThrow();
        Organization organization = organizations.findById(currentUser.organizationId()).orElseThrow();
        return new CurrentUserResponse(
                user.getId(),
                user.getUsername(),
                user.getEmail(),
                new CurrentUserResponse.OrganizationSummary(
                        organization.getId(), organization.getCode(), organization.getName()),
                userRoles.findRoleCodes(user.getId()),
                // None until a temporary password is replaced, as on every request (decision 56).
                user.isMustChangePassword()
                        ? List.of()
                        : userRoles.findPermissionKeys(user.getId()).stream().sorted().toList(),
                user.isMustChangePassword());
    }
}
