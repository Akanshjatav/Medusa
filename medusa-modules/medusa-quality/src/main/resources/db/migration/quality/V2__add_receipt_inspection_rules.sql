-- Products whose purchased goods must be inspected on receipt (V2 Phase 9, Step 3, decision 46).
-- A posted goods receipt opens an inspection for its lines of these products; other lines go
-- straight into available stock. Customer returns are always inspected.
CREATE TABLE quality_product_rules (
    organization_id    uuid         NOT NULL REFERENCES organizations (id),
    product_id         uuid         NOT NULL,
    inspect_on_receipt boolean      NOT NULL,
    note               varchar(500),
    updated_at         timestamptz  NOT NULL,
    updated_by         uuid         NOT NULL REFERENCES users (id),
    version            bigint       NOT NULL,
    CONSTRAINT pk_quality_product_rules PRIMARY KEY (organization_id, product_id)
);
