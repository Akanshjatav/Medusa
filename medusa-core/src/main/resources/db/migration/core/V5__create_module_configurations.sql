-- Only values that an administrator set. Defaults stay in the module's code.
-- organization_id is null for the value of the whole instance.
CREATE TABLE module_configurations (
    id                uuid          PRIMARY KEY,
    module_id         uuid          NOT NULL REFERENCES modules (id),
    organization_id   uuid          REFERENCES organizations (id),
    configuration_key varchar(150)  NOT NULL,
    value             varchar(4000) NOT NULL,
    created_at        timestamptz   NOT NULL,
    updated_at        timestamptz   NOT NULL,
    CONSTRAINT uq_module_configurations
        UNIQUE NULLS NOT DISTINCT (module_id, organization_id, configuration_key)
);
