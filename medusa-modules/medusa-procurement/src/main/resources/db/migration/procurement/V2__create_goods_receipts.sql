-- Goods receipts of purchase orders (V2 Phase 7, Step 4, decisions 35 and 37). A draft receipt
-- changes nothing. Posting it receives the stock through medusa-inventory-api in the same
-- transaction, adds the quantities to the order lines and keeps the stock document's ID.
CREATE TABLE procurement_goods_receipts (
    id                uuid          PRIMARY KEY,
    organization_id   uuid          NOT NULL REFERENCES organizations (id),
    number            varchar(20)   NOT NULL,
    status            varchar(20)   NOT NULL,
    purchase_order_id uuid          NOT NULL,
    warehouse_id      uuid          NOT NULL,
    delivery_note     varchar(100),
    note              varchar(2000),
    created_at        timestamptz   NOT NULL,
    updated_at        timestamptz   NOT NULL,
    created_by        uuid          NOT NULL REFERENCES users (id),
    posted_at         timestamptz,
    posted_by         uuid          REFERENCES users (id),
    posting_date      date,
    stock_document_id uuid,
    version           bigint        NOT NULL,
    CONSTRAINT uq_procurement_goods_receipts_number UNIQUE (organization_id, number),
    CONSTRAINT uq_procurement_goods_receipts_organization UNIQUE (organization_id, id),
    CONSTRAINT uq_procurement_goods_receipts_stock UNIQUE (stock_document_id),
    CONSTRAINT ck_procurement_goods_receipts_status CHECK (status IN ('DRAFT', 'POSTED', 'CANCELLED')),
    -- A posted receipt always has its stock document, and only a posted one has.
    CONSTRAINT ck_procurement_goods_receipts_posted CHECK ((status = 'POSTED') = (stock_document_id IS NOT NULL)),
    CONSTRAINT fk_procurement_goods_receipts_order FOREIGN KEY (organization_id, purchase_order_id)
        REFERENCES procurement_purchase_orders (organization_id, id)
);

CREATE INDEX ix_procurement_goods_receipts_order ON procurement_goods_receipts (purchase_order_id);
CREATE INDEX ix_procurement_goods_receipts_status ON procurement_goods_receipts (organization_id, status);

CREATE TABLE procurement_goods_receipt_lines (
    id                     uuid          PRIMARY KEY,
    organization_id        uuid          NOT NULL,
    goods_receipt_id       uuid          NOT NULL,
    line_number            smallint      NOT NULL,
    purchase_order_line_id uuid          NOT NULL REFERENCES procurement_purchase_order_lines (id),
    product_id             uuid          NOT NULL,
    unit_id                uuid          NOT NULL,
    quantity               numeric(19, 4) NOT NULL,
    CONSTRAINT uq_procurement_goods_receipt_lines_number UNIQUE (goods_receipt_id, line_number),
    CONSTRAINT uq_procurement_goods_receipt_lines_order_line UNIQUE (goods_receipt_id, purchase_order_line_id),
    CONSTRAINT ck_procurement_goods_receipt_lines_quantity CHECK (quantity > 0),
    CONSTRAINT fk_procurement_goods_receipt_lines_receipt FOREIGN KEY (organization_id, goods_receipt_id)
        REFERENCES procurement_goods_receipts (organization_id, id) ON DELETE CASCADE
);

CREATE INDEX ix_procurement_goods_receipt_lines_order_line ON procurement_goods_receipt_lines (purchase_order_line_id);
