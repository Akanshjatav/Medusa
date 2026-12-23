package com.medusa.modules.quality.dto;

import com.medusa.modules.quality.domain.DecisionAction;
import com.medusa.modules.quality.domain.Stage;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** @param stockDocumentId the stock issue of a scrap; null otherwise */
public record DecisionResponse(UUID id, UUID lineId, Stage from, DecisionAction action, BigDecimal quantity,
        String note, UUID stockDocumentId, Instant decidedAt, UUID decidedBy) {
}
