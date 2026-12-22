-- Stock reservations (V2 Phase 8, decision 38). Available stock is on_hand - reserved.
-- reserved is the sum of the reservations of the same stock; both change only under the row lock
-- of inventory_stock_balances.

ALTER TABLE inventory_stock_balances
    ADD COLUMN reserved numeric(19,4) NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_inventory_stock_balances_reserved CHECK (reserved >= 0);

CREATE TABLE inventory_stock_reservations (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    holder          varchar(100)  NOT NULL,
    product_id      uuid          NOT NULL,
    warehouse_id    uuid          NOT NULL,
    location_id     uuid,
    quantity        numeric(19,4) NOT NULL,
    created_at      timestamptz   NOT NULL,
    updated_at      timestamptz   NOT NULL,
    CONSTRAINT uq_inventory_stock_reservations_holder UNIQUE (organization_id, holder),
    CONSTRAINT fk_inventory_stock_reservations_product FOREIGN KEY (organization_id, product_id)
        REFERENCES inventory_products (organization_id, id),
    CONSTRAINT ck_inventory_stock_reservations_quantity CHECK (quantity > 0)
);

CREATE INDEX ix_inventory_stock_reservations_stock
    ON inventory_stock_reservations (organization_id, product_id, warehouse_id);
