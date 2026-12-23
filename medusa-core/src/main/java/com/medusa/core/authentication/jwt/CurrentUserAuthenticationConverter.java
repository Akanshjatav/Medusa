package com.medusa.core.authentication.jwt;

import com.medusa.core.organizations.entity.Organization;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.security.PasswordChangeFilter;
import com.medusa.core.users.entity.User;
import com.medusa.core.users.repository.UserOrganizationRepository;
import com.medusa.core.users.repository.UserRepository;
import com.medusa.core.users.repository.UserRoleRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/**
 * Runs on every request that carries a valid token. It loads the user again, so a deactivated user
 * is rejected at once even though the token has not expired, and so is a token issued before the
 * password last changed.
 */
@Component
class CurrentUserAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {

    /** The only authority of a user who must replace a temporary password. */
    static final String PASSWORD_CHANGE_REQUIRED = PasswordChangeFilter.AUTHORITY;

    private final UserRepository users;
    private final UserOrganizationRepository memberships;
    private final UserRoleRepository userRoles;

    CurrentUserAuthenticationConverter(
            UserRepository users, UserOrganizationRepository memberships, UserRoleRepository userRoles) {
        this.users = users;
        this.memberships = memberships;
        this.userRoles = userRoles;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        User user = users.findById(UUID.fromString(jwt.getSubject()))
                .filter(User::isActive)
                .orElseThrow(() -> new InvalidBearerTokenException("The user is missing or inactive"));
        Instant issued = jwt.getIssuedAt();
        if (issued == null || issued.isBefore(user.getPasswordChangedAt())) {
            throw new InvalidBearerTokenException("The password has changed since the token was issued");
        }
        Organization organization = memberships.findActiveOrganizations(user.getId()).stream()
                .findFirst()
                .orElseThrow(() -> new InvalidBearerTokenException("The user has no active organization"));
        // Until a temporary password is replaced, the user holds no permission (decision 56).
        List<SimpleGrantedAuthority> authorities = user.isMustChangePassword()
                ? List.of(new SimpleGrantedAuthority(PASSWORD_CHANGE_REQUIRED))
                : userRoles.findPermissionKeys(user.getId()).stream().map(SimpleGrantedAuthority::new).toList();
        return UsernamePasswordAuthenticationToken.authenticated(
                new CurrentUser(user.getId(), user.getUsername(), organization.getId()), jwt, authorities);
    }
}
