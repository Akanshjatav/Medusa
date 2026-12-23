-- Dispatches of sales orders (V2 Phase 8, Step 4, decision 41). A draft changes nothing. Posting
-- issues the reserved stock through medusa-inventory-api in the same transaction, once per
-- dispatch (key 'sales.dispatch:<id>'), and adds the quantities to the order lines.
ALTER TABLE sales_orders
    ADD COLUMN closed_at timestamptz,
    ADD COLUMN closed_by uuid REFERENCES users (id);

CREATE TABLE sales_dispatches (
    id                uuid          PRIMARY KEY,
    organization_id   uuid          NOT NULL REFERENCES organizations (id),
    number            varchar(20)   NOT NULL,
    status            varchar(20)   NOT NULL,
    sales_order_id    uuid          NOT NULL,
    warehouse_id      uuid          NOT NULL,
    carrier_reference varchar(100),
    note              varchar(2000),
    created_at        timestamptz   NOT NULL,
    updated_at        timestamptz   NOT NULL,
    created_by        uuid          NOT NULL REFERENCES users (id),
    posted_at         timestamptz,
    posted_by         uuid          REFERENCES users (id),
    posting_date      date,
    stock_document_id uuid,
    version           bigint        NOT NULL,
    CONSTRAINT uq_sales_dispatches_number UNIQUE (organization_id, number),
    CONSTRAINT uq_sales_dispatches_organization UNIQUE (organization_id, id),
    CONSTRAINT uq_sales_dispatches_stock UNIQUE (stock_document_id),
    CONSTRAINT ck_sales_dispatches_status CHECK (status IN ('DRAFT', 'POSTED', 'CANCELLED')),
    -- A posted dispatch always has its stock document, and only a posted one has.
    CONSTRAINT ck_sales_dispatches_posted CHECK ((status = 'POSTED') = (stock_document_id IS NOT NULL)),
    CONSTRAINT fk_sales_dispatches_order FOREIGN KEY (organization_id, sales_order_id)
        REFERENCES sales_orders (organization_id, id)
);

CREATE INDEX ix_sales_dispatches_order ON sales_dispatches (sales_order_id);
CREATE INDEX ix_sales_dispatches_status ON sales_dispatches (organization_id, status);

-- Quantities in the product's base unit, as the order line's reservation counts them.
CREATE TABLE sales_dispatch_lines (
    id                  uuid           PRIMARY KEY,
    organization_id     uuid           NOT NULL,
    dispatch_id         uuid           NOT NULL,
    line_number         smallint       NOT NULL,
    sales_order_line_id uuid           NOT NULL REFERENCES sales_order_lines (id),
    product_id          uuid           NOT NULL,
    quantity            numeric(19, 4) NOT NULL,
    CONSTRAINT uq_sales_dispatch_lines_number UNIQUE (dispatch_id, line_number),
    CONSTRAINT uq_sales_dispatch_lines_order_line UNIQUE (dispatch_id, sales_order_line_id),
    CONSTRAINT ck_sales_dispatch_lines_quantity CHECK (quantity > 0),
    CONSTRAINT fk_sales_dispatch_lines_dispatch FOREIGN KEY (organization_id, dispatch_id)
        REFERENCES sales_dispatches (organization_id, id) ON DELETE CASCADE
);
