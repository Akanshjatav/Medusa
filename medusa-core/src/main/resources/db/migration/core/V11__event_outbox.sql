-- Events recorded in the transaction that caused them, and their delivery to each receiver
-- (decision 58).
CREATE TABLE outbox_events (
    id              uuid PRIMARY KEY,
    organization_id uuid NOT NULL REFERENCES organizations (id),
    type            varchar(100) NOT NULL,
    payload         jsonb NOT NULL,
    occurred_at     timestamptz NOT NULL
);

CREATE TABLE event_deliveries (
    id              uuid PRIMARY KEY,
    event_id        uuid NOT NULL REFERENCES outbox_events (id),
    receiver        varchar(200) NOT NULL,
    status          varchar(20) NOT NULL,
    attempts        int NOT NULL DEFAULT 0,
    next_attempt_at timestamptz NOT NULL,
    last_error      varchar(1000),
    finished_at     timestamptz,
    CONSTRAINT uq_event_deliveries UNIQUE (event_id, receiver),
    CONSTRAINT ck_event_deliveries_status CHECK (status IN ('PENDING', 'DELIVERED', 'SKIPPED', 'STUCK'))
);

CREATE INDEX ix_event_deliveries_due ON event_deliveries (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX ix_event_deliveries_status ON event_deliveries (status);
