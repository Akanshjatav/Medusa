-- Values of custom fields (decision 32), keyed by field key. The platform checks them against the
-- published fields before they are saved; the database only keeps their shape and size in bounds.
ALTER TABLE inventory_products
    ADD COLUMN custom_attributes jsonb NOT NULL DEFAULT '{}',
    ADD CONSTRAINT ck_inventory_products_custom_attributes
        CHECK (jsonb_typeof(custom_attributes) = 'object' AND octet_length(custom_attributes::text) <= 65536);
