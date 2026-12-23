package com.medusa.core.users.service;

import com.medusa.contracts.security.Directory;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

/** Answers modules' questions about roles and people without handing out the identity tables. */
@Service
class DirectoryService implements Directory {

    private final JdbcClient jdbc;

    DirectoryService(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean roleExists(UUID organizationId, String roleCode) {
        return roleCode != null && jdbc.sql("""
                select exists (select 1 from roles
                    where code = :code and (organization_id is null or organization_id = :organization))""")
                .param("code", roleCode).param("organization", organizationId).query(Boolean.class).single();
    }

    @Override
    public Optional<UUID> userId(UUID organizationId, String username) {
        if (username == null) {
            return Optional.empty();
        }
        return jdbc.sql("""
                select u.id from users u join user_organizations o on o.user_id = u.id
                where u.username = :username and u.active and o.organization_id = :organization""")
                .param("username", username.toLowerCase(Locale.ROOT)).param("organization", organizationId)
                .query(UUID.class).optional();
    }

    @Override
    public Set<String> roleCodes(UUID userId) {
        return new HashSet<>(jdbc.sql("select r.code from roles r join user_roles u on u.role_id = r.id where u.user_id = :user")
                .param("user", userId).query(String.class).list());
    }

    @Override
    public Map<UUID, String> usernames(Collection<UUID> userIds) {
        Map<UUID, String> names = new HashMap<>();
        if (userIds.isEmpty()) {
            return names;
        }
        jdbc.sql("select id, username from users where id in (:ids)").param("ids", Set.copyOf(userIds))
                .query((rs, row) -> names.put(rs.getObject(1, UUID.class), rs.getString(2))).list();
        return names;
    }
}
