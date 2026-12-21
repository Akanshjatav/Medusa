-- Partial reversals (decision 31). A document may be reversed in several parts, but each of its
-- lines at most once in total. So the link moves from "one reversal per document" to the lines.
ALTER TABLE inventory_stock_document_lines ADD COLUMN reverses_line_id uuid;

-- Until now every reversal repeated all lines of its original, with the same line numbers. Posted
-- lines are protected, so the protection is off for this one statement.
ALTER TABLE inventory_stock_document_lines DISABLE TRIGGER tg_inventory_stock_document_lines_protect;
UPDATE inventory_stock_document_lines l
    SET reverses_line_id = original.id
    FROM inventory_stock_documents d, inventory_stock_document_lines original
    WHERE d.id = l.document_id AND d.reverses_id IS NOT NULL
      AND original.document_id = d.reverses_id AND original.line_number = l.line_number;
ALTER TABLE inventory_stock_document_lines ENABLE TRIGGER tg_inventory_stock_document_lines_protect;

ALTER TABLE inventory_stock_document_lines
    ADD CONSTRAINT fk_inventory_stock_document_lines_reverses FOREIGN KEY (organization_id, reverses_line_id)
        REFERENCES inventory_stock_document_lines (organization_id, id);
CREATE INDEX ix_inventory_stock_document_lines_reverses
    ON inventory_stock_document_lines (reverses_line_id) WHERE reverses_line_id IS NOT NULL;

ALTER TABLE inventory_stock_documents DROP CONSTRAINT uq_inventory_stock_documents_reverses;
CREATE INDEX ix_inventory_stock_documents_reverses
    ON inventory_stock_documents (reverses_id) WHERE reverses_id IS NOT NULL;

-- A reversal line moves the same stock as its original line the other way, and all reversals of
-- a line together never move more than the line did. Locking the original line makes this hold
-- for simultaneous reversals too.
CREATE FUNCTION inventory_check_stock_reversal_line() RETURNS trigger LANGUAGE plpgsql AS $$
DECLARE
    document inventory_stock_documents%ROWTYPE;
    original inventory_stock_document_lines%ROWTYPE;
    reversed numeric;
BEGIN
    SELECT * INTO document FROM inventory_stock_documents WHERE id = NEW.document_id;
    IF (document.type = 'REVERSAL') <> (NEW.reverses_line_id IS NOT NULL) THEN
        RAISE EXCEPTION 'Only a line of a reversal reverses another line, and it always does'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    IF NEW.reverses_line_id IS NULL THEN
        RETURN NEW;
    END IF;
    SELECT * INTO original FROM inventory_stock_document_lines WHERE id = NEW.reverses_line_id FOR UPDATE;
    IF original.document_id IS DISTINCT FROM document.reverses_id
            OR original.product_id <> NEW.product_id
            OR original.location_id IS DISTINCT FROM NEW.location_id
            OR original.direction = NEW.direction THEN
        RAISE EXCEPTION 'A reversal line must undo a line of the reversed document'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    SELECT coalesce(sum(base_quantity), 0) INTO reversed FROM inventory_stock_document_lines
        WHERE reverses_line_id = NEW.reverses_line_id AND id <> NEW.id;
    IF reversed + NEW.base_quantity > original.base_quantity THEN
        RAISE EXCEPTION 'A line cannot be reversed by more than it moved'
            USING ERRCODE = 'integrity_constraint_violation';
    END IF;
    RETURN NEW;
END;
$$;

CREATE TRIGGER tg_inventory_stock_document_lines_reversal
    BEFORE INSERT OR UPDATE ON inventory_stock_document_lines
    FOR EACH ROW EXECUTE FUNCTION inventory_check_stock_reversal_line();
