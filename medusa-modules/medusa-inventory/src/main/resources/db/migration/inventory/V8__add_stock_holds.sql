-- Held stock (V2 Phase 9, decision 44): parts of on-hand that may not be used, either waiting for
-- inspection or blocked. Like reservations, each hold belongs to a holder and is for one product in
-- one warehouse; the balance row's inspection and blocked are the sums of its holds and change only
-- under that row's lock. Available = on_hand - reserved - inspection - blocked.

ALTER TABLE inventory_stock_balances
    ADD COLUMN inspection numeric(19,4) NOT NULL DEFAULT 0,
    ADD COLUMN blocked    numeric(19,4) NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_inventory_stock_balances_inspection CHECK (inspection >= 0),
    ADD CONSTRAINT ck_inventory_stock_balances_blocked CHECK (blocked >= 0);

CREATE TABLE inventory_stock_holds (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    holder          varchar(100)  NOT NULL,
    state           varchar(20)   NOT NULL,
    product_id      uuid          NOT NULL,
    warehouse_id    uuid          NOT NULL,
    location_id     uuid,
    quantity        numeric(19,4) NOT NULL,
    created_at      timestamptz   NOT NULL,
    updated_at      timestamptz   NOT NULL,
    CONSTRAINT uq_inventory_stock_holds_holder UNIQUE (organization_id, holder),
    CONSTRAINT fk_inventory_stock_holds_product FOREIGN KEY (organization_id, product_id)
        REFERENCES inventory_products (organization_id, id),
    CONSTRAINT ck_inventory_stock_holds_state CHECK (state IN ('INSPECTION', 'BLOCKED')),
    CONSTRAINT ck_inventory_stock_holds_quantity CHECK (quantity > 0)
);

CREATE INDEX ix_inventory_stock_holds_stock
    ON inventory_stock_holds (organization_id, product_id, warehouse_id);

-- Every change of a hold, kept for good: who held, released or scrapped what, and why.
CREATE TABLE inventory_stock_hold_changes (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    holder          varchar(100)  NOT NULL,
    product_id      uuid          NOT NULL,
    warehouse_id    uuid          NOT NULL,
    -- The state before and after; null when there was no hold.
    state_before    varchar(20),
    state_after     varchar(20),
    quantity_before numeric(19,4) NOT NULL,
    quantity_after  numeric(19,4) NOT NULL,
    -- HOLD, RELEASE or SCRAP.
    action          varchar(20)   NOT NULL,
    reference       varchar(100),
    note            varchar(500),
    stock_document_id uuid,
    created_at      timestamptz   NOT NULL,
    created_by      uuid          NOT NULL,
    CONSTRAINT fk_inventory_stock_hold_changes_product FOREIGN KEY (organization_id, product_id)
        REFERENCES inventory_products (organization_id, id),
    CONSTRAINT ck_inventory_stock_hold_changes_action CHECK (action IN ('HOLD', 'RELEASE', 'SCRAP'))
);

CREATE INDEX ix_inventory_stock_hold_changes_holder
    ON inventory_stock_hold_changes (organization_id, holder, created_at);

-- The history is append-only.
CREATE FUNCTION inventory_stock_hold_changes_append_only() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'The history of held stock cannot be changed or deleted.';
END $$;

CREATE TRIGGER tg_inventory_stock_hold_changes_append_only
    BEFORE UPDATE OR DELETE ON inventory_stock_hold_changes
    FOR EACH ROW EXECUTE FUNCTION inventory_stock_hold_changes_append_only();
