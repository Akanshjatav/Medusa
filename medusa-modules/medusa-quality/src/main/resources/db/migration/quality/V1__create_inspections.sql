-- Inspections of goods held back from use (V2 Phase 9, Step 2, decision 45). The goods stay in
-- Inventory; each inspection line holds them there through medusa-inventory-api, as
-- 'quality.inspection-line:<id>' while they wait and 'quality.blocked-line:<id>' once blocked.
-- An inspector releases them to stock, scraps them, or blocks them.
CREATE TABLE quality_number_sequences (
    organization_id uuid        NOT NULL REFERENCES organizations (id),
    kind            varchar(20) NOT NULL,
    last_value      bigint      NOT NULL,
    PRIMARY KEY (organization_id, kind),
    CONSTRAINT ck_quality_number_sequences_value CHECK (last_value > 0)
);

-- One per source document, such as a posted customer return; made once even when asked twice.
CREATE TABLE quality_inspections (
    id                uuid          PRIMARY KEY,
    organization_id   uuid          NOT NULL REFERENCES organizations (id),
    number            varchar(20)   NOT NULL,
    status            varchar(20)   NOT NULL,
    source            varchar(40)   NOT NULL,
    source_id         uuid          NOT NULL,
    source_reference  varchar(100)  NOT NULL,
    source_note       varchar(500),
    warehouse_id      uuid          NOT NULL,
    created_at        timestamptz   NOT NULL,
    updated_at        timestamptz   NOT NULL,
    created_by        uuid          NOT NULL REFERENCES users (id),
    finished_at       timestamptz,
    version           bigint        NOT NULL,
    CONSTRAINT uq_quality_inspections_number UNIQUE (organization_id, number),
    CONSTRAINT uq_quality_inspections_organization UNIQUE (organization_id, id),
    CONSTRAINT uq_quality_inspections_source UNIQUE (organization_id, source, source_id),
    CONSTRAINT ck_quality_inspections_status CHECK (status IN ('OPEN', 'BLOCKED', 'DONE')),
    CONSTRAINT ck_quality_inspections_finished CHECK ((status = 'DONE') = (finished_at IS NOT NULL))
);

CREATE INDEX ix_quality_inspections_status ON quality_inspections (organization_id, status);

-- Quantities in the product's base unit. Waiting = quantity - released - scrapped - blocked.
CREATE TABLE quality_inspection_lines (
    id              uuid           PRIMARY KEY,
    organization_id uuid           NOT NULL,
    inspection_id   uuid           NOT NULL,
    line_number     smallint       NOT NULL,
    source_line_id  uuid           NOT NULL,
    product_id      uuid           NOT NULL,
    unit_id         uuid           NOT NULL,
    quantity        numeric(19, 4) NOT NULL,
    released        numeric(19, 4) NOT NULL DEFAULT 0,
    scrapped        numeric(19, 4) NOT NULL DEFAULT 0,
    blocked         numeric(19, 4) NOT NULL DEFAULT 0,
    CONSTRAINT uq_quality_inspection_lines_number UNIQUE (inspection_id, line_number),
    CONSTRAINT uq_quality_inspection_lines_source UNIQUE (inspection_id, source_line_id),
    CONSTRAINT ck_quality_inspection_lines_quantity CHECK (quantity > 0),
    CONSTRAINT ck_quality_inspection_lines_parts CHECK (released >= 0 AND scrapped >= 0 AND blocked >= 0
        AND released + scrapped + blocked <= quantity),
    CONSTRAINT fk_quality_inspection_lines_inspection FOREIGN KEY (organization_id, inspection_id)
        REFERENCES quality_inspections (organization_id, id)
);

-- Every decision, never changed: what was moved from waiting or blocked, and where to.
CREATE TABLE quality_inspection_decisions (
    id                uuid           PRIMARY KEY,
    organization_id   uuid           NOT NULL,
    inspection_id     uuid           NOT NULL,
    line_id           uuid           NOT NULL REFERENCES quality_inspection_lines (id),
    from_stage        varchar(20)    NOT NULL,
    action            varchar(20)    NOT NULL,
    quantity          numeric(19, 4) NOT NULL,
    note              varchar(500),
    stock_document_id uuid,
    decided_at        timestamptz    NOT NULL,
    decided_by        uuid           NOT NULL REFERENCES users (id),
    CONSTRAINT ck_quality_inspection_decisions_from CHECK (from_stage IN ('WAITING', 'BLOCKED')),
    CONSTRAINT ck_quality_inspection_decisions_action CHECK (action IN ('RELEASE', 'BLOCK', 'SCRAP')),
    CONSTRAINT ck_quality_inspection_decisions_move CHECK (NOT (from_stage = 'BLOCKED' AND action = 'BLOCK')),
    CONSTRAINT ck_quality_inspection_decisions_quantity CHECK (quantity > 0),
    CONSTRAINT ck_quality_inspection_decisions_scrap CHECK ((action = 'SCRAP') = (stock_document_id IS NOT NULL)),
    CONSTRAINT fk_quality_inspection_decisions_inspection FOREIGN KEY (organization_id, inspection_id)
        REFERENCES quality_inspections (organization_id, id)
);

CREATE INDEX ix_quality_inspection_decisions_inspection ON quality_inspection_decisions (inspection_id, decided_at);

CREATE FUNCTION quality_inspection_decisions_unchanged() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'Inspection decisions cannot be changed or deleted';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER tr_quality_inspection_decisions_unchanged
    BEFORE UPDATE OR DELETE ON quality_inspection_decisions
    FOR EACH ROW EXECUTE FUNCTION quality_inspection_decisions_unchanged();

-- The Idempotency-Key of each request that decided, so a repeated request decides nothing.
CREATE TABLE quality_decision_requests (
    organization_id uuid         NOT NULL REFERENCES organizations (id),
    idempotency_key varchar(100) NOT NULL,
    request_hash    varchar(64)  NOT NULL,
    inspection_id   uuid         NOT NULL,
    created_at      timestamptz  NOT NULL,
    created_by      uuid         NOT NULL REFERENCES users (id),
    CONSTRAINT pk_quality_decision_requests PRIMARY KEY (organization_id, idempotency_key)
);
