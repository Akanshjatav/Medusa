package com.medusa.modules.procurement.api;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A purchase requisition another module asks for, such as a replenishment suggestion.
 *
 * @param neededBy optional
 * @param note optional, at most 2000 characters
 * @param lines one to 200
 */
public record RequisitionDraft(UUID warehouseId, LocalDate neededBy, String note, List<Line> lines) {

    public RequisitionDraft {
        lines = List.copyOf(lines);
    }

    /** @param quantity in {@code unitId}, above zero */
    public record Line(UUID productId, UUID unitId, BigDecimal quantity, String note) {
    }
}
