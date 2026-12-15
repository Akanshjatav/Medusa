-- module_id is the permanent identifier that the module declares; id is internal.
CREATE TABLE modules (
    id                  uuid         PRIMARY KEY,
    module_id           varchar(100) NOT NULL,
    name                varchar(100) NOT NULL,
    description         varchar(500) NOT NULL,
    version             varchar(50)  NOT NULL,
    registration_status varchar(20)  NOT NULL,
    activation_status   varchar(20)  NOT NULL,
    created_at          timestamptz  NOT NULL,
    updated_at          timestamptz  NOT NULL,
    CONSTRAINT uq_modules_module_id UNIQUE (module_id),
    CONSTRAINT ck_modules_registration_status CHECK (registration_status IN ('REGISTERED', 'MISSING')),
    CONSTRAINT ck_modules_activation_status CHECK (activation_status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_modules_missing_is_inactive
        CHECK (registration_status = 'REGISTERED' OR activation_status = 'INACTIVE')
);

-- The other module is named by its identifier, because it may not be installed.
CREATE TABLE module_dependencies (
    id                   uuid         PRIMARY KEY,
    module_id            uuid         NOT NULL REFERENCES modules (id),
    depends_on_module_id varchar(100) NOT NULL,
    created_at           timestamptz  NOT NULL,
    CONSTRAINT uq_module_dependencies UNIQUE (module_id, depends_on_module_id)
);
