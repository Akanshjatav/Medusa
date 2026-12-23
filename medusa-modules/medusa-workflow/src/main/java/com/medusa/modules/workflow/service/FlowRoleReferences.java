package com.medusa.modules.workflow.service;

import com.medusa.contracts.security.RoleReferences;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/**
 * Flows that name a role: a draft or published version asks it or escalates to it, or an open task
 * waits for it. Such a role cannot be deleted.
 */
@Component
class FlowRoleReferences implements RoleReferences {

    private final JdbcClient jdbc;

    FlowRoleReferences(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public List<String> roleReferences(UUID organizationId, String roleCode) {
        List<String> found = new ArrayList<>(jdbc.sql("""
                select 'Approval flow ' || d.name || ', version ' || v.number
                from workflow_definition_versions v
                join workflow_definitions d on d.organization_id = v.organization_id and d.id = v.definition_id
                where v.organization_id = :organization and v.status in ('DRAFT', 'PUBLISHED')
                  and exists (select 1 from jsonb_array_elements(v.steps) step
                      where exists (select 1 from jsonb_array_elements(step -> 'assignees') a
                                    where a ->> 'type' = 'ROLE' and a ->> 'value' = :code)
                         or (step #>> '{deadline,escalateTo,type}' = 'ROLE'
                             and step #>> '{deadline,escalateTo,value}' = :code))
                order by d.name, v.number""")
                .param("organization", organizationId).param("code", roleCode).query(String.class).list());
        long open = jdbc.sql("""
                select count(*) from workflow_tasks
                where organization_id = :organization and status = 'OPEN'
                  and assignee_type = 'ROLE' and assignee_value = :code""")
                .param("organization", organizationId).param("code", roleCode).query(Long.class).single();
        if (open > 0) {
            found.add(open == 1 ? "1 open approval task" : open + " open approval tasks");
        }
        return found;
    }
}
