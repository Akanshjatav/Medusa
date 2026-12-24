-- Reports pick movements by posting date; counting a period's movements reads only this index.
CREATE INDEX ix_inventory_stock_movements_posting ON inventory_stock_movements (organization_id, posting_date);
