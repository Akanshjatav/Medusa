package com.medusa.modules.quality.dto;

import com.medusa.modules.quality.domain.RecallResolution;
import com.medusa.modules.quality.domain.RecallStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * @param unit the product's base unit, in which the quantities are
 * @param salesActive false when Sales is not active; {@code dispatches} is then empty
 * @param dispatches oldest first, at most 500
 */
public record RecallResponse(UUID id, String number, RecallStatus status, ProductReference product, UnitReference unit,
        LocalDate dispatchedFrom, LocalDate dispatchedTo, String reason, Instant createdAt, UUID createdBy,
        Instant closedAt, UUID closedBy, RecallResolution resolution, String closingNote, long version,
        List<RecallStockResponse> stock, boolean salesActive, List<AffectedDispatch> dispatches) {
}
