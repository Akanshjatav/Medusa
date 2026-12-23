-- Sales orders (V2 Phase 8, Step 3, decision 40). A confirmed order reserves stock in Inventory,
-- one reservation per line with the holder 'sales.order-line:<line id>'. Prices are not part of
-- Phase 8.
CREATE TABLE sales_number_sequences (
    organization_id uuid        NOT NULL REFERENCES organizations (id),
    kind            varchar(20) NOT NULL,
    last_value      bigint      NOT NULL,
    PRIMARY KEY (organization_id, kind),
    CONSTRAINT ck_sales_number_sequences_value CHECK (last_value > 0)
);

CREATE TABLE sales_orders (
    id                  uuid          PRIMARY KEY,
    organization_id     uuid          NOT NULL REFERENCES organizations (id),
    number              varchar(20)   NOT NULL,
    status              varchar(20)   NOT NULL,
    customer_id         uuid          NOT NULL,
    warehouse_id        uuid          NOT NULL,
    requested_on        date,
    customer_reference  varchar(100),
    note                varchar(2000),
    -- A copy of the customer's address when the order was saved; later changes to the customer's
    -- addresses never change it. address_id names where it came from.
    address_id          uuid,
    address_label       varchar(100),
    address_line1       varchar(200),
    address_line2       varchar(200),
    address_city        varchar(100),
    address_region      varchar(100),
    address_postal_code varchar(20),
    address_country     varchar(2),
    created_at          timestamptz   NOT NULL,
    updated_at          timestamptz   NOT NULL,
    created_by          uuid          NOT NULL REFERENCES users (id),
    confirmed_at        timestamptz,
    confirmed_by        uuid          REFERENCES users (id),
    cancelled_at        timestamptz,
    cancelled_by        uuid          REFERENCES users (id),
    version             bigint        NOT NULL,
    CONSTRAINT uq_sales_orders_number UNIQUE (organization_id, number),
    CONSTRAINT uq_sales_orders_organization UNIQUE (organization_id, id),
    -- PARTLY_DISPATCHED, DISPATCHED and CLOSED are set by dispatches (Step 4).
    CONSTRAINT ck_sales_orders_status CHECK (status IN ('DRAFT', 'CONFIRMED', 'PARTLY_DISPATCHED',
        'DISPATCHED', 'CLOSED', 'CANCELLED')),
    CONSTRAINT ck_sales_orders_confirmed CHECK (status IN ('DRAFT', 'CANCELLED') OR confirmed_at IS NOT NULL),
    CONSTRAINT ck_sales_orders_address CHECK (status = 'DRAFT' OR status = 'CANCELLED'
        OR (address_line1 IS NOT NULL AND address_city IS NOT NULL AND address_country IS NOT NULL)),
    CONSTRAINT fk_sales_orders_customer FOREIGN KEY (organization_id, customer_id)
        REFERENCES sales_customers (organization_id, id)
);

CREATE INDEX ix_sales_orders_status ON sales_orders (organization_id, status);
CREATE INDEX ix_sales_orders_customer ON sales_orders (customer_id);

-- Quantities in the line's unit; base_quantity and reserved are in the product's base unit, as
-- Inventory counts them, and are filled in when the order is confirmed.
CREATE TABLE sales_order_lines (
    id                 uuid           PRIMARY KEY,
    organization_id    uuid           NOT NULL,
    sales_order_id     uuid           NOT NULL,
    line_number        smallint       NOT NULL,
    product_id         uuid           NOT NULL,
    unit_id            uuid           NOT NULL,
    quantity           numeric(19, 4) NOT NULL,
    base_quantity      numeric(19, 4),
    reserved           numeric(19, 4) NOT NULL,
    dispatched         numeric(19, 4) NOT NULL,
    note               varchar(500),
    CONSTRAINT uq_sales_order_lines_number UNIQUE (sales_order_id, line_number),
    CONSTRAINT ck_sales_order_lines_quantity CHECK (quantity > 0),
    CONSTRAINT ck_sales_order_lines_reserved CHECK (reserved >= 0 AND dispatched >= 0
        AND (base_quantity IS NULL OR reserved + dispatched <= base_quantity)),
    CONSTRAINT fk_sales_order_lines_order FOREIGN KEY (organization_id, sales_order_id)
        REFERENCES sales_orders (organization_id, id) ON DELETE CASCADE
);
