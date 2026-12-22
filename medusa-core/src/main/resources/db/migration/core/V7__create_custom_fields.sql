-- Custom fields (decision 32). One set for the whole instance. A field keeps its key forever;
-- what it looks like is in versions: at most one draft and one published version at a time.
-- Values are not here: each module keeps them as JSON on its own records.
CREATE TABLE custom_fields (
    id          uuid         PRIMARY KEY,
    module_id   varchar(100) NOT NULL REFERENCES modules (module_id),
    entity_key  varchar(100) NOT NULL,
    field_key   varchar(50)  NOT NULL,
    created_at  timestamptz  NOT NULL,
    created_by  uuid         NOT NULL REFERENCES users (id),
    CONSTRAINT uq_custom_fields_key UNIQUE (entity_key, field_key)
);

CREATE TABLE custom_field_versions (
    id             uuid          PRIMARY KEY,
    field_id       uuid          NOT NULL REFERENCES custom_fields (id) ON DELETE CASCADE,
    version        integer       NOT NULL,
    status         varchar(20)   NOT NULL,
    label          varchar(100)  NOT NULL,
    description    varchar(500),
    type           varchar(20)   NOT NULL,
    required       boolean       NOT NULL,
    position       integer       NOT NULL,
    list_column    boolean       NOT NULL,
    max_length     integer,
    minimum        numeric(19,4),
    maximum        numeric(19,4),
    decimal_places smallint,
    created_at     timestamptz   NOT NULL,
    created_by     uuid          NOT NULL REFERENCES users (id),
    published_at   timestamptz,
    published_by   uuid          REFERENCES users (id),
    CONSTRAINT uq_custom_field_versions UNIQUE (field_id, version),
    CONSTRAINT ck_custom_field_versions_version CHECK (version > 0),
    CONSTRAINT ck_custom_field_versions_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'SUPERSEDED')),
    CONSTRAINT ck_custom_field_versions_type
        CHECK (type IN ('TEXT', 'LONG_TEXT', 'INTEGER', 'DECIMAL', 'BOOLEAN', 'DATE', 'CHOICE')),
    CONSTRAINT ck_custom_field_versions_published CHECK ((status = 'DRAFT') = (published_at IS NULL))
);
CREATE UNIQUE INDEX uq_custom_field_versions_draft ON custom_field_versions (field_id) WHERE status = 'DRAFT';
CREATE UNIQUE INDEX uq_custom_field_versions_published
    ON custom_field_versions (field_id) WHERE status = 'PUBLISHED';

CREATE TABLE custom_field_options (
    version_id uuid         NOT NULL REFERENCES custom_field_versions (id) ON DELETE CASCADE,
    position   smallint     NOT NULL,
    value      varchar(50)  NOT NULL,
    label      varchar(100) NOT NULL,
    PRIMARY KEY (version_id, position),
    CONSTRAINT uq_custom_field_options_value UNIQUE (version_id, value)
);

-- A version that was published never changes, except that it is replaced; only a draft is deleted.
-- So any published version can be brought back exactly as it was.
CREATE FUNCTION custom_field_versions_protect() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP = 'DELETE' THEN
        IF OLD.status <> 'DRAFT' THEN
            RAISE EXCEPTION 'A published custom field version cannot be deleted'
                USING ERRCODE = 'integrity_constraint_violation';
        END IF;
        RETURN OLD;
    END IF;
    IF OLD.status = 'SUPERSEDED'
            OR (OLD.status = 'PUBLISHED' AND NEW.status <> 'SUPERSEDED')
            OR (OLD.status = 'DRAFT' AND NEW.status <> 'PUBLISHED')
            OR (NEW.field_id, NEW.version, NEW.label, NEW.description, NEW.type, NEW.required, NEW.position,
                NEW.list_column, NEW.max_length, NEW.minimum, NEW.maximum, NEW.decimal_places, NEW.created_at,
                NEW.created_by)
               IS DISTINCT FROM
               (OLD.field_id, OLD.version, OLD.label, OLD.description, OLD.type, OLD.required, OLD.position,
                OLD.list_column, OLD.max_length, OLD.minimum, OLD.maximum, OLD.decimal_places, OLD.created_at,
                OLD.created_by)
            OR (OLD.status = 'PUBLISHED' AND (NEW.published_at, NEW.published_by)
                IS DISTINCT FROM (OLD.published_at, OLD.published_by)) THEN
        RAISE EXCEPTION 'A custom field version changes only from draft to published to superseded'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$;
CREATE TRIGGER tg_custom_field_versions_protect
    BEFORE UPDATE OR DELETE ON custom_field_versions
    FOR EACH ROW EXECUTE FUNCTION custom_field_versions_protect();

CREATE FUNCTION custom_field_options_protect() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    state varchar(20);
BEGIN
    SELECT status INTO state FROM custom_field_versions
        WHERE id = CASE WHEN TG_OP = 'INSERT' THEN NEW.version_id ELSE OLD.version_id END;
    -- No row: the version itself is being deleted, which its own trigger allows only for drafts.
    IF state IS NOT NULL AND state <> 'DRAFT' THEN
        RAISE EXCEPTION 'The options of a published custom field version cannot change'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN CASE WHEN TG_OP = 'DELETE' THEN OLD ELSE NEW END;
END;
$$;
CREATE TRIGGER tg_custom_field_options_protect
    BEFORE INSERT OR UPDATE OR DELETE ON custom_field_options
    FOR EACH ROW EXECUTE FUNCTION custom_field_options_protect();
