package com.medusa.modules.quality.dto;

import com.medusa.modules.quality.domain.InspectionStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * @param source what the goods came from, such as {@code sales.return}
 * @param sourceReference that document's number, such as RET-00001
 * @param decisions oldest first
 */
public record InspectionResponse(UUID id, String number, InspectionStatus status, String source, UUID sourceId,
        String sourceReference, String sourceNote, WarehouseReference warehouse, Instant createdAt, UUID createdBy,
        Instant updatedAt, Instant finishedAt, long version, List<InspectionLineResponse> lines,
        List<DecisionResponse> decisions) {
}
