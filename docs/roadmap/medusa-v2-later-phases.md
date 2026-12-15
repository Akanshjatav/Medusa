# MEDUSA V2: Later-Phase Specifications (Phase 7 onward)

Companion to the MEDUSA V2 prompt. Read this only when starting Phase 7 or later. All rules in the main V2 prompt and `docs/COMPATIBILITY_CONTRACT.md` still apply, including the module dependency direction in V2 Section 10A.

## Additional Supply-Chain Modules

### Warehouse Operations (`medusa-wms`)

Receiving, putaway, picking, packing, dispatch, cycle counting, and warehouse transfers. Lives in `medusa-wms`, which depends on `medusa-warehouse-api` and `medusa-inventory-api`. Storage locations (zones, aisles, racks, bins) are master data in `medusa-warehouse`. Consume Inventory's published stock commands; never update its balance tables directly.

### Supplier Management

Supplier profiles, categories, product associations, documents, lead times, performance, evaluation.

### Procurement

Requisitions, RFQs, quotations/comparison, purchase orders, approvals, goods receipts, quality inspection integration, purchase returns. Goods receipt posting must invoke Inventory through an idempotent command with an exactly-once business effect (even if a request is retried); purchase order creation does not post stock.

### Sales and Distribution

Customers (supply-chain customer master only), sales orders, availability checks, reservations, partial fulfillment, picking, dispatch, shipment tracking, returns. Availability and reservation must be checked through Inventory's published interfaces.

### Inventory Planning

Min/max stock, reorder points, safety stock, replenishment suggestions, lead times, overstock/stockout monitoring; forecasting remains a future extension.

### Returns, Reverse Logistics, and Quality

Return authorization, stock disposition, quarantine, inspection, recalls, and traceability. Use explicit inventory transactions and preserve audit history.

## Workflow Engine

Build reusable, persisted workflow definitions and execution instances with sequential/parallel approvals, conditional branches, role/user assignment, rejection/resubmission, escalation, timeouts, notifications, history, and versioning.

Execution must be auditable, idempotent, retry-safe, and tied to a specific published definition version. Separate definition, instance, task, and history models. Build a reliable execution engine before a visual designer. Workflow actions must invoke authorized module commands; never bypass business invariants.

## Declarative Business Rules

Support typed conditions, logical operators, priorities, activation/deactivation, ordering, validation, history, and approved action types. Examples: extra approval for high-value purchase orders; expired products cannot be issued; low stock creates replenishment suggestions.

Do not allow arbitrary code/SQL execution. Prevent recursion and conflicting actions. **Hard business invariants must remain in domain services even when rules are disabled.**
