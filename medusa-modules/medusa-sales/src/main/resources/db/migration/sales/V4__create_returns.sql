-- Customer returns of dispatched goods (V2 Phase 8, Step 5, decision 42). A draft changes
-- nothing. Posting receives the stock back through medusa-inventory-api in the same transaction,
-- once per return (key 'sales.return:<id>'), and adds the quantities to the order lines.
-- Inspection and quarantine of returned goods come with Phase 9.
ALTER TABLE sales_order_lines
    ADD COLUMN returned numeric(19, 4) NOT NULL DEFAULT 0,
    ADD CONSTRAINT ck_sales_order_lines_returned CHECK (returned >= 0 AND returned <= dispatched);

CREATE TABLE sales_returns (
    id                 uuid          PRIMARY KEY,
    organization_id    uuid          NOT NULL REFERENCES organizations (id),
    number             varchar(20)   NOT NULL,
    status             varchar(20)   NOT NULL,
    sales_order_id     uuid          NOT NULL,
    warehouse_id       uuid          NOT NULL,
    reason             varchar(500)  NOT NULL,
    customer_reference varchar(100),
    note               varchar(2000),
    created_at         timestamptz   NOT NULL,
    updated_at         timestamptz   NOT NULL,
    created_by         uuid          NOT NULL REFERENCES users (id),
    posted_at          timestamptz,
    posted_by          uuid          REFERENCES users (id),
    posting_date       date,
    stock_document_id  uuid,
    version            bigint        NOT NULL,
    CONSTRAINT uq_sales_returns_number UNIQUE (organization_id, number),
    CONSTRAINT uq_sales_returns_organization UNIQUE (organization_id, id),
    CONSTRAINT uq_sales_returns_stock UNIQUE (stock_document_id),
    CONSTRAINT ck_sales_returns_status CHECK (status IN ('DRAFT', 'POSTED', 'CANCELLED')),
    CONSTRAINT ck_sales_returns_posted CHECK ((status = 'POSTED') = (stock_document_id IS NOT NULL)),
    CONSTRAINT fk_sales_returns_order FOREIGN KEY (organization_id, sales_order_id)
        REFERENCES sales_orders (organization_id, id)
);

CREATE INDEX ix_sales_returns_order ON sales_returns (sales_order_id);
CREATE INDEX ix_sales_returns_status ON sales_returns (organization_id, status);

-- Quantities in the product's base unit, as dispatched.
CREATE TABLE sales_return_lines (
    id                  uuid           PRIMARY KEY,
    organization_id     uuid           NOT NULL,
    return_id           uuid           NOT NULL,
    line_number         smallint       NOT NULL,
    sales_order_line_id uuid           NOT NULL REFERENCES sales_order_lines (id),
    product_id          uuid           NOT NULL,
    quantity            numeric(19, 4) NOT NULL,
    CONSTRAINT uq_sales_return_lines_number UNIQUE (return_id, line_number),
    CONSTRAINT uq_sales_return_lines_order_line UNIQUE (return_id, sales_order_line_id),
    CONSTRAINT ck_sales_return_lines_quantity CHECK (quantity > 0),
    CONSTRAINT fk_sales_return_lines_return FOREIGN KEY (organization_id, return_id)
        REFERENCES sales_returns (organization_id, id) ON DELETE CASCADE
);
