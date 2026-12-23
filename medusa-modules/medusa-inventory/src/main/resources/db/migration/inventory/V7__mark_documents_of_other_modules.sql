-- A stock document that another module made through the published API (a goods receipt, a dispatch,
-- a customer return) belongs to that module's record. It is undone there, never reversed here, so
-- the two cannot drift apart.
ALTER TABLE inventory_stock_documents
    ADD COLUMN made_by_module boolean NOT NULL DEFAULT false;

-- Documents made before this column: the published API always posts under the caller's key, and the
-- modules that use it so far name their keys after themselves.
UPDATE inventory_stock_documents d
SET made_by_module = true
FROM inventory_stock_commands c
WHERE c.organization_id = d.organization_id
  AND c.document_id = d.id
  AND (c.idempotency_key LIKE 'procurement.%' OR c.idempotency_key LIKE 'sales.%');
