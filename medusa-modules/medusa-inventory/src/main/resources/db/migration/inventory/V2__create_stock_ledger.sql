-- Stock documents, the posted movement ledger and stock balances (decision 28).
--
-- A document is a draft until it is posted or cancelled; after that neither it nor its lines can
-- change. Posting writes one movement per line and updates the balances in the same transaction.
-- Movements are never changed or deleted. Balances are the sum of the movements, in base units,
-- and never go below zero. The triggers below enforce this even for SQL that bypasses the module.
--
-- warehouse_id belongs to medusa-warehouse, so it has no foreign key (decision 26). location_id
-- is part of stock identity and stays null until storage locations exist.

CREATE TABLE inventory_stock_documents (
    id              uuid         PRIMARY KEY,
    organization_id uuid         NOT NULL REFERENCES organizations (id),
    type            varchar(20)  NOT NULL,
    status          varchar(20)  NOT NULL,
    warehouse_id    uuid         NOT NULL,
    reference       varchar(100),
    note            varchar(2000),
    posting_date    date,
    posted_at       timestamptz,
    posted_by       uuid         REFERENCES users (id),
    cancelled_at    timestamptz,
    cancelled_by    uuid         REFERENCES users (id),
    created_at      timestamptz  NOT NULL,
    updated_at      timestamptz  NOT NULL,
    created_by      uuid         NOT NULL REFERENCES users (id),
    version         bigint       NOT NULL,
    CONSTRAINT uq_inventory_stock_documents_organization UNIQUE (organization_id, id),
    CONSTRAINT ck_inventory_stock_documents_type CHECK (type IN ('RECEIPT', 'ISSUE', 'ADJUSTMENT')),
    CONSTRAINT ck_inventory_stock_documents_status CHECK (status IN ('DRAFT', 'POSTED', 'CANCELLED')),
    CONSTRAINT ck_inventory_stock_documents_posted CHECK (
        (status = 'POSTED') = (posting_date IS NOT NULL AND posted_at IS NOT NULL AND posted_by IS NOT NULL)),
    CONSTRAINT ck_inventory_stock_documents_cancelled CHECK (
        (status = 'CANCELLED') = (cancelled_at IS NOT NULL AND cancelled_by IS NOT NULL))
);

CREATE INDEX ix_inventory_stock_documents_list
    ON inventory_stock_documents (organization_id, created_at DESC);

-- quantity is entered in unit_id; base_quantity is the same amount in the product's base unit.
-- Both are positive; direction says whether the line adds stock (1) or removes it (-1).
CREATE TABLE inventory_stock_document_lines (
    id              uuid          PRIMARY KEY,
    document_id     uuid          NOT NULL,
    organization_id uuid          NOT NULL,
    line_number     smallint      NOT NULL,
    product_id      uuid          NOT NULL,
    location_id     uuid,
    unit_id         uuid          NOT NULL,
    quantity        numeric(19,4) NOT NULL,
    base_quantity   numeric(19,4) NOT NULL,
    direction       smallint      NOT NULL,
    CONSTRAINT uq_inventory_stock_document_lines_number UNIQUE (document_id, line_number),
    CONSTRAINT uq_inventory_stock_document_lines_organization UNIQUE (organization_id, id),
    CONSTRAINT fk_inventory_stock_document_lines_document FOREIGN KEY (organization_id, document_id)
        REFERENCES inventory_stock_documents (organization_id, id),
    CONSTRAINT fk_inventory_stock_document_lines_product FOREIGN KEY (organization_id, product_id)
        REFERENCES inventory_products (organization_id, id),
    CONSTRAINT fk_inventory_stock_document_lines_unit FOREIGN KEY (organization_id, unit_id)
        REFERENCES inventory_units (organization_id, id),
    CONSTRAINT ck_inventory_stock_document_lines_quantity CHECK (quantity > 0 AND base_quantity > 0),
    CONSTRAINT ck_inventory_stock_document_lines_direction CHECK (direction IN (1, -1))
);

-- The ledger. quantity is signed and in the product's base unit. One movement per document line,
-- so a document can never be posted twice.
CREATE TABLE inventory_stock_movements (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    document_id     uuid          NOT NULL,
    line_id         uuid          NOT NULL,
    product_id      uuid          NOT NULL,
    warehouse_id    uuid          NOT NULL,
    location_id     uuid,
    quantity        numeric(19,4) NOT NULL,
    posting_date    date          NOT NULL,
    posted_at       timestamptz   NOT NULL,
    posted_by       uuid          NOT NULL REFERENCES users (id),
    CONSTRAINT uq_inventory_stock_movements_line UNIQUE (line_id),
    CONSTRAINT fk_inventory_stock_movements_document FOREIGN KEY (organization_id, document_id)
        REFERENCES inventory_stock_documents (organization_id, id),
    CONSTRAINT fk_inventory_stock_movements_line FOREIGN KEY (organization_id, line_id)
        REFERENCES inventory_stock_document_lines (organization_id, id),
    CONSTRAINT fk_inventory_stock_movements_product FOREIGN KEY (organization_id, product_id)
        REFERENCES inventory_products (organization_id, id),
    CONSTRAINT ck_inventory_stock_movements_quantity CHECK (quantity <> 0)
);

CREATE INDEX ix_inventory_stock_movements_stock
    ON inventory_stock_movements (organization_id, product_id, warehouse_id, posted_at);

-- On-hand stock per product, warehouse and location, maintained by posting.
CREATE TABLE inventory_stock_balances (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    product_id      uuid          NOT NULL,
    warehouse_id    uuid          NOT NULL,
    location_id     uuid,
    on_hand         numeric(19,4) NOT NULL,
    updated_at      timestamptz   NOT NULL,
    CONSTRAINT uq_inventory_stock_balances_stock
        UNIQUE NULLS NOT DISTINCT (organization_id, product_id, warehouse_id, location_id),
    CONSTRAINT fk_inventory_stock_balances_product FOREIGN KEY (organization_id, product_id)
        REFERENCES inventory_products (organization_id, id),
    CONSTRAINT ck_inventory_stock_balances_on_hand CHECK (on_hand >= 0)
);

-- Posted and cancelled documents never change, and only drafts may be deleted.
CREATE FUNCTION inventory_protect_stock_document() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.status <> 'DRAFT' THEN
        RAISE EXCEPTION 'Stock document % is % and cannot change', OLD.id, OLD.status
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tg_inventory_stock_documents_protect
    BEFORE UPDATE OR DELETE ON inventory_stock_documents
    FOR EACH ROW EXECUTE FUNCTION inventory_protect_stock_document();

-- Lines may be added, changed or removed only while their document is a draft.
CREATE FUNCTION inventory_protect_stock_document_line() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    document_status varchar(20);
BEGIN
    SELECT status INTO document_status FROM inventory_stock_documents
        WHERE id = CASE WHEN TG_OP = 'DELETE' THEN OLD.document_id ELSE NEW.document_id END;
    IF document_status IS DISTINCT FROM 'DRAFT' THEN
        RAISE EXCEPTION 'Lines of a % stock document cannot change', document_status
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF TG_OP = 'UPDATE' AND NEW.document_id <> OLD.document_id THEN
        RAISE EXCEPTION 'A line cannot move to another document'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF TG_OP = 'DELETE' THEN
        RETURN OLD;
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tg_inventory_stock_document_lines_protect
    BEFORE INSERT OR UPDATE OR DELETE ON inventory_stock_document_lines
    FOR EACH ROW EXECUTE FUNCTION inventory_protect_stock_document_line();

-- The ledger is append-only.
CREATE FUNCTION inventory_protect_stock_movement() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Stock movements cannot be changed or deleted'
        USING ERRCODE = 'integrity_constraint_violation';
END;
$$;

CREATE TRIGGER tg_inventory_stock_movements_protect
    BEFORE UPDATE OR DELETE ON inventory_stock_movements
    FOR EACH ROW EXECUTE FUNCTION inventory_protect_stock_movement();

-- A movement may only be written for a document that is posted, at the same moment. Posting
-- updates the document first and then writes its movements.
CREATE FUNCTION inventory_check_stock_movement() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    document inventory_stock_documents%ROWTYPE;
BEGIN
    SELECT * INTO document FROM inventory_stock_documents WHERE id = NEW.document_id;
    IF document.status IS DISTINCT FROM 'POSTED' OR document.warehouse_id <> NEW.warehouse_id
            OR document.posted_at <> NEW.posted_at OR document.posting_date <> NEW.posting_date THEN
        RAISE EXCEPTION 'A movement must match its posted document'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tg_inventory_stock_movements_check
    BEFORE INSERT ON inventory_stock_movements
    FOR EACH ROW EXECUTE FUNCTION inventory_check_stock_movement();
