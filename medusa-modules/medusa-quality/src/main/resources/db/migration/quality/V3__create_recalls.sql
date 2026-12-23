-- Recalls of a product (V2 Phase 9, Step 4, decision 47). Opening a recall blocks the product's
-- free stock in the warehouses named, through medusa-inventory-api, under
-- 'quality.recall:<recall id>:<warehouse id>'. Closing it releases or scraps that stock. The
-- customers who received the product are read from Sales when it is shown. No batches or lots yet.
CREATE TABLE quality_recalls (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL REFERENCES organizations (id),
    number          varchar(20)   NOT NULL,
    status          varchar(20)   NOT NULL,
    product_id      uuid          NOT NULL,
    dispatched_from date          NOT NULL,
    dispatched_to   date          NOT NULL,
    reason          varchar(500)  NOT NULL,
    created_at      timestamptz   NOT NULL,
    created_by      uuid          NOT NULL REFERENCES users (id),
    closed_at       timestamptz,
    closed_by       uuid          REFERENCES users (id),
    resolution      varchar(20),
    closing_note    varchar(500),
    version         bigint        NOT NULL,
    CONSTRAINT uq_quality_recalls_number UNIQUE (organization_id, number),
    CONSTRAINT uq_quality_recalls_organization UNIQUE (organization_id, id),
    CONSTRAINT ck_quality_recalls_status CHECK (status IN ('OPEN', 'CLOSED')),
    CONSTRAINT ck_quality_recalls_dates CHECK (dispatched_from <= dispatched_to),
    CONSTRAINT ck_quality_recalls_resolution CHECK (resolution IN ('RELEASE', 'SCRAP')),
    CONSTRAINT ck_quality_recalls_closed CHECK ((status = 'CLOSED') = (closed_at IS NOT NULL AND resolution IS NOT NULL))
);

CREATE INDEX ix_quality_recalls_status ON quality_recalls (organization_id, status);

-- Per warehouse: what was blocked when the recall opened, in the product's base unit, and what
-- became of it.
CREATE TABLE quality_recall_stock (
    organization_id   uuid           NOT NULL,
    recall_id         uuid           NOT NULL,
    warehouse_id      uuid           NOT NULL,
    blocked           numeric(19, 4) NOT NULL,
    released          numeric(19, 4) NOT NULL DEFAULT 0,
    scrapped          numeric(19, 4) NOT NULL DEFAULT 0,
    stock_document_id uuid,
    CONSTRAINT pk_quality_recall_stock PRIMARY KEY (recall_id, warehouse_id),
    CONSTRAINT ck_quality_recall_stock_quantities CHECK (blocked >= 0 AND released >= 0 AND scrapped >= 0
        AND released + scrapped <= blocked),
    CONSTRAINT fk_quality_recall_stock_recall FOREIGN KEY (organization_id, recall_id)
        REFERENCES quality_recalls (organization_id, id)
);
