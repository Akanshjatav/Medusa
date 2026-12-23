-- Stock levels to keep per product and warehouse (V2 Phase 9, Step 5, decision 48). Quantities in
-- the product's base unit. Suggestions are worked out when asked for and are not stored; a
-- requisition made from them is stored by Procurement.
CREATE TABLE planning_stock_plans (
    organization_id uuid           NOT NULL REFERENCES organizations (id),
    product_id      uuid           NOT NULL,
    warehouse_id    uuid           NOT NULL,
    minimum         numeric(19, 4) NOT NULL,
    reorder_point   numeric(19, 4) NOT NULL,
    maximum         numeric(19, 4) NOT NULL,
    lead_time_days  integer        NOT NULL,
    updated_at      timestamptz    NOT NULL,
    updated_by      uuid           NOT NULL REFERENCES users (id),
    version         bigint         NOT NULL,
    CONSTRAINT pk_planning_stock_plans PRIMARY KEY (organization_id, warehouse_id, product_id),
    CONSTRAINT ck_planning_stock_plans_levels CHECK (minimum >= 0 AND minimum <= reorder_point
        AND reorder_point < maximum),
    CONSTRAINT ck_planning_stock_plans_lead_time CHECK (lead_time_days BETWEEN 0 AND 365)
);
