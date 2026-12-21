-- Reversals and idempotent stock commands (decision 29).

-- A reversal is a posted document that undoes another one completely. The original is not touched.
-- The unique constraint makes a second reversal of the same document impossible.
ALTER TABLE inventory_stock_documents ADD COLUMN reverses_id uuid;
ALTER TABLE inventory_stock_documents DROP CONSTRAINT ck_inventory_stock_documents_type;
ALTER TABLE inventory_stock_documents
    ADD CONSTRAINT ck_inventory_stock_documents_type
        CHECK (type IN ('RECEIPT', 'ISSUE', 'ADJUSTMENT', 'REVERSAL')),
    ADD CONSTRAINT ck_inventory_stock_documents_reverses
        CHECK ((type = 'REVERSAL') = (reverses_id IS NOT NULL)),
    ADD CONSTRAINT uq_inventory_stock_documents_reverses UNIQUE (reverses_id),
    ADD CONSTRAINT fk_inventory_stock_documents_reverses FOREIGN KEY (organization_id, reverses_id)
        REFERENCES inventory_stock_documents (organization_id, id);

-- One row per successful stock command. The row is written in the command's own transaction, so a
-- refused command leaves none and its key can be used again.
CREATE TABLE inventory_stock_commands (
    organization_id uuid         NOT NULL REFERENCES organizations (id),
    idempotency_key varchar(100) NOT NULL,
    -- SHA-256 of the operation and its content, to recognise a key reused for something else.
    request_hash    char(64)     NOT NULL,
    -- Filled in before the transaction ends.
    document_id     uuid,
    created_at      timestamptz  NOT NULL,
    created_by      uuid         NOT NULL REFERENCES users (id),
    CONSTRAINT uq_inventory_stock_commands_key UNIQUE (organization_id, idempotency_key),
    CONSTRAINT fk_inventory_stock_commands_document FOREIGN KEY (organization_id, document_id)
        REFERENCES inventory_stock_documents (organization_id, id)
);
