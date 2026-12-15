-- The reference only works when the catalog's migrations ran first.
CREATE TABLE test_orders_orders (
    id      uuid PRIMARY KEY,
    item_id uuid NOT NULL REFERENCES test_catalog_items (id)
);
