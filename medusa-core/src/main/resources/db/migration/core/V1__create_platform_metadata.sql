-- Key/value facts about the platform itself, keyed by stable string keys.
CREATE TABLE platform_metadata (
    id             uuid         PRIMARY KEY,
    metadata_key   varchar(100) NOT NULL,
    metadata_value text         NOT NULL,
    created_at     timestamptz  NOT NULL DEFAULT now(),
    updated_at     timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT uq_platform_metadata_key UNIQUE (metadata_key)
);
