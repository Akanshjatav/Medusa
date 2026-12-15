-- Append-only record of sensitive actions. Actor and organization are plain values, not foreign
-- keys, so that audit history never blocks or follows changes to other tables.
-- Never store passwords, tokens or keys here.
CREATE TABLE audit_events (
    id              uuid         PRIMARY KEY,
    instance_id     varchar(100) NOT NULL,
    actor_id        uuid,
    organization_id uuid,
    action          varchar(100) NOT NULL,
    target          varchar(200),
    detail          varchar(500),
    correlation_id  varchar(64),
    created_at      timestamptz  NOT NULL
);
CREATE INDEX ix_audit_events_created_at ON audit_events (created_at);
CREATE INDEX ix_audit_events_actor ON audit_events (actor_id, created_at);
