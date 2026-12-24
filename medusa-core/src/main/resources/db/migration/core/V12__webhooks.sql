-- Outside systems that receive chosen events, signed with a secret of their own (decision 59).
CREATE TABLE webhooks (
    id               uuid PRIMARY KEY,
    organization_id  uuid NOT NULL REFERENCES organizations (id),
    name             varchar(100) NOT NULL,
    url              varchar(2000) NOT NULL,
    -- AES-GCM with a key made from MEDUSA_WEBHOOK_KEY: twelve bytes of nonce, then the cipher text.
    secret           bytea NOT NULL,
    active           boolean NOT NULL,
    created_at       timestamptz NOT NULL,
    updated_at       timestamptz NOT NULL,
    CONSTRAINT uq_webhooks_name UNIQUE (organization_id, name)
);

CREATE TABLE webhook_events (
    webhook_id uuid NOT NULL REFERENCES webhooks (id) ON DELETE CASCADE,
    event_type varchar(100) NOT NULL,
    PRIMARY KEY (webhook_id, event_type)
);

CREATE TABLE webhook_deliveries (
    id               uuid PRIMARY KEY,
    webhook_id       uuid NOT NULL REFERENCES webhooks (id) ON DELETE CASCADE,
    event_id         uuid NOT NULL REFERENCES outbox_events (id),
    status           varchar(20) NOT NULL,
    attempts         int NOT NULL DEFAULT 0,
    next_attempt_at  timestamptz NOT NULL,
    status_code      int,
    response_ms      int,
    last_error       varchar(1000),
    response_excerpt varchar(500),
    created_at       timestamptz NOT NULL,
    finished_at      timestamptz,
    CONSTRAINT uq_webhook_deliveries UNIQUE (webhook_id, event_id),
    CONSTRAINT ck_webhook_deliveries_status CHECK (status IN ('PENDING', 'DELIVERED', 'FAILED', 'SKIPPED'))
);

CREATE INDEX ix_webhook_deliveries_due ON webhook_deliveries (next_attempt_at) WHERE status = 'PENDING';
CREATE INDEX ix_webhook_deliveries_log ON webhook_deliveries (webhook_id, created_at DESC);
CREATE INDEX ix_webhook_deliveries_finished ON webhook_deliveries (finished_at) WHERE finished_at IS NOT NULL;
