package com.medusa.modules.rules.service;

import com.medusa.contracts.security.RoleReferences;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Business rules that ask for a role, switched on or off. Such a role cannot be deleted. */
@Component
class RuleRoleReferences implements RoleReferences {

    private final JdbcClient jdbc;

    RuleRoleReferences(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<String> roleReferences(UUID organizationId, String roleCode) {
        return jdbc.sql("""
                select 'Business rule ' || name from rules_rules
                where organization_id = :organization and role = :code order by name""")
                .param("organization", organizationId).param("code", roleCode).query(String.class).list();
    }
}
