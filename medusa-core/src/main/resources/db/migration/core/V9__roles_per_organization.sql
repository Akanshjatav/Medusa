-- Roles belong to an organization (decision 55). A role without one is built in and shared by
-- every organization, like the platform administrator; nobody can change it from the API.
ALTER TABLE roles ADD COLUMN organization_id uuid REFERENCES organizations (id);

-- Roles made before this belong to the organization of the first person given them, or else to
-- the oldest organization. The administrator stays built in.
UPDATE roles r SET organization_id = coalesce(
        (SELECT uo.organization_id FROM user_roles ur
                JOIN user_organizations uo ON uo.user_id = ur.user_id
         WHERE ur.role_id = r.id ORDER BY ur.created_at, uo.created_at LIMIT 1),
        (SELECT o.id FROM organizations o ORDER BY o.created_at LIMIT 1))
WHERE r.code <> 'platform-administrator';

ALTER TABLE roles DROP CONSTRAINT uq_roles_code;
CREATE UNIQUE INDEX uq_roles_built_in_code ON roles (code) WHERE organization_id IS NULL;
ALTER TABLE roles ADD CONSTRAINT uq_roles_organization_code UNIQUE (organization_id, code);
