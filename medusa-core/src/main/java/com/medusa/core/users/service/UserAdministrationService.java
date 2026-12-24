package com.medusa.core.users.service;

import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.authorization.entity.Role;
import com.medusa.core.authorization.repository.RoleRepository;
import com.medusa.core.authorization.service.PlatformRoleSynchronizer;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.common.response.PageResponse;
import com.medusa.core.organizations.repository.OrganizationRepository;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.users.dto.CreateUserRequest;
import com.medusa.core.users.dto.UserResponse;
import com.medusa.core.users.entity.User;
import com.medusa.core.users.entity.UserOrganization;
import com.medusa.core.users.entity.UserRole;
import com.medusa.core.users.repository.UserOrganizationRepository;
import com.medusa.core.users.repository.UserRepository;
import com.medusa.core.users.repository.UserRoleRepository;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages the users of the caller's organization. A user of another organization is treated as if
 * it did not exist.
 */
@Service
public class UserAdministrationService {

    private final UserRepository users;
    private final OrganizationRepository organizations;
    private final UserOrganizationRepository memberships;
    private final RoleRepository roles;
    private final UserRoleRepository userRoles;
    private final PasswordEncoder passwordEncoder;
    private final AuditService audit;
    private final HeldPermissions held;

    UserAdministrationService(
            UserRepository users,
            OrganizationRepository organizations,
            UserOrganizationRepository memberships,
            RoleRepository roles,
            UserRoleRepository userRoles,
            PasswordEncoder passwordEncoder,
            AuditService audit,
            HeldPermissions held) {
        this.users = users;
        this.organizations = organizations;
        this.memberships = memberships;
        this.roles = roles;
        this.userRoles = userRoles;
        this.passwordEncoder = passwordEncoder;
        this.audit = audit;
        this.held = held;
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.USER_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<UserResponse> list(CurrentUser caller, int page, int size, String search, Sort sort) {
        Page<User> found = users.findMembers(
                caller.organizationId(), containing(search), PageRequest.of(page, size, sort));
        Map<UUID, List<String>> roleCodes = userRoles
                .findWithRoles(found.stream().map(User::getId).toList()).stream()
                .collect(Collectors.groupingBy(
                        assignment -> assignment.getUser().getId(),
                        Collectors.mapping(assignment -> assignment.getRole().getCode(), Collectors.toList())));
        return PageResponse.of(found, found.stream()
                .map(user -> UserResponse.from(user, roleCodes.getOrDefault(user.getId(), List.of())))
                .toList());
    }

    /** The new user joins the caller's organization, has no roles yet and must choose a new password. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.USER_CREATE + "')")
    @Transactional
    public UserResponse create(CurrentUser caller, CreateUserRequest request) {
        Passwords.requireEncodable(request.password());
        if (users.existsByUsername(User.normalize(request.username()))) {
            throw new ApiException(HttpStatus.CONFLICT, "USERNAME_TAKEN", "This username is already in use.");
        }
        if (users.existsByEmail(User.normalize(request.email()))) {
            throw new ApiException(HttpStatus.CONFLICT, "EMAIL_TAKEN", "This email is already in use.");
        }
        User user = new User(request.username(), request.email(), "-");
        // The administrator chose this password, so the new user must choose their own at the first login.
        user.changePassword(passwordEncoder.encode(request.password()), true, Instant.now());
        user = users.saveAndFlush(user);
        memberships.save(new UserOrganization(
                user, organizations.getReferenceById(caller.organizationId())));
        record(caller, "user.created", user, null);
        return describe(user);
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.USER_READ + "')")
    @Transactional(readOnly = true)
    public UserResponse get(CurrentUser caller, UUID userId) {
        return describe(find(caller, userId));
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.USER_ACTIVATE + "')")
    @Transactional
    public UserResponse activate(CurrentUser caller, UUID userId) {
        User user = find(caller, userId);
        if (!user.isActive()) {
            user.activate();
            users.flush();
            record(caller, "user.activated", user, null);
        }
        return describe(user);
    }

    /**
     * Sets a temporary password that the user must replace at the next login; their tokens stop
     * working and a lock is lifted (decision 56). Not for yourself, and only for people whose
     * permissions you hold all of: a reset must not open a stronger account.
     */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.USER_RESET_PASSWORD + "')")
    @Transactional
    public UserResponse resetPassword(CurrentUser caller, UUID userId, String temporaryPassword) {
        Passwords.requireEncodable(temporaryPassword);
        if (userId.equals(caller.id())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "OWN_PASSWORD",
                    "Change your own password from your account menu.");
        }
        find(caller, userId);
        User user = users.lockById(userId).orElseThrow();
        held.require(caller, userRoles.findPermissionKeys(user.getId()));
        user.changePassword(passwordEncoder.encode(temporaryPassword), true, Instant.now());
        users.flush();
        record(caller, "user.password-reset", user, null);
        return describe(user);
    }

    /** Lifts a lock from too many wrong passwords. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.USER_ACTIVATE + "')")
    @Transactional
    public UserResponse unlock(CurrentUser caller, UUID userId) {
        find(caller, userId);
        User user = users.lockById(userId).orElseThrow();
        if (user.isLocked(Instant.now())) {
            user.unlock();
            users.flush();
            record(caller, "user.unlocked", user, null);
        }
        return describe(user);
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.USER_DEACTIVATE + "')")
    @Transactional
    public UserResponse deactivate(CurrentUser caller, UUID userId) {
        lockAdministratorRole();
        User user = find(caller, userId);
        if (user.isActive()) {
            user.deactivate();
            users.flush();
            requireAnActiveAdministrator();
            record(caller, "user.deactivated", user, null);
        }
        return describe(user);
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.USER_ASSIGN_ROLES + "')")
    @Transactional
    public UserResponse assignRoles(CurrentUser caller, UUID userId, Set<UUID> roleIds) {
        lockAdministratorRole();
        User user = find(caller, userId);
        if (user.getId().equals(caller.id())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "OWN_ROLES",
                    "You cannot change your own roles. Ask another administrator.");
        }
        // Locked, so that a role cannot be deleted while it is being given.
        List<Role> wanted = roles.lockAllById(roleIds).stream()
                .filter(role -> role.isAvailableTo(caller.organizationId()))
                .toList();
        if (wanted.size() != roleIds.size()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_ROLE", "One or more roles do not exist.");
        }
        List<UserRole> current = userRoles.findWithRoles(List.of(userId));
        Set<UUID> currentIds = current.stream()
                .map(assignment -> assignment.getRole().getId())
                .collect(Collectors.toSet());

        List<UserRole> removed = current.stream()
                .filter(assignment -> !roleIds.contains(assignment.getRole().getId()))
                .toList();
        List<Role> added = wanted.stream().filter(role -> !currentIds.contains(role.getId())).toList();
        if (!removed.isEmpty() || !added.isEmpty()) {
            // Giving or taking a role gives or takes its permissions: only those the caller holds.
            Set<UUID> changed = new HashSet<>(added.stream().map(Role::getId).toList());
            removed.forEach(assignment -> changed.add(assignment.getRole().getId()));
            held.require(caller, held.permissionKeys(changed).values().stream()
                    .flatMap(Set::stream).collect(Collectors.toSet()));
            userRoles.deleteAll(removed);
            userRoles.saveAll(added.stream().map(role -> new UserRole(user, role)).toList());
            userRoles.flush();
            requireAnActiveAdministrator();
            record(caller, "user.roles-changed", user, "added " + codes(added)
                    + ", removed " + codes(removed.stream().map(UserRole::getRole).toList()));
        }
        return describe(user);
    }

    private User find(CurrentUser caller, UUID userId) {
        return users.findMember(userId, caller.organizationId())
                .orElseThrow(() -> new ApiException(
                        HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "There is no such user in your organization."));
    }

    /** Makes competing changes wait, so two of them cannot each remove the other's administrator. */
    private void lockAdministratorRole() {
        roles.lockByCode(PlatformRoleSynchronizer.ADMINISTRATOR_ROLE).orElseThrow();
    }

    private void requireAnActiveAdministrator() {
        if (userRoles.countActiveUsers(PlatformRoleSynchronizer.ADMINISTRATOR_ROLE) == 0) {
            throw new ApiException(
                    HttpStatus.CONFLICT, "LAST_ADMINISTRATOR", "At least one active administrator must remain.");
        }
    }

    private UserResponse describe(User user) {
        return UserResponse.from(user, userRoles.findRoleCodes(user.getId()));
    }

    private void record(CurrentUser caller, String action, User user, String detail) {
        audit.record(action, caller.id(), caller.organizationId(), "user:" + user.getId(), detail);
    }

    private static List<String> codes(List<Role> roles) {
        return roles.stream().map(Role::getCode).sorted().toList();
    }

    /** A LIKE pattern that finds the text anywhere, with the text's own wildcards taken literally. */
    private static String containing(String search) {
        String escaped = search.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
