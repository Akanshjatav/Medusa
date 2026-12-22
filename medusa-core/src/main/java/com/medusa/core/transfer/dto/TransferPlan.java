package com.medusa.core.transfer.dto;

import java.time.Instant;
import java.util.List;

/**
 * What an import does, or would do.
 *
 * @param applicable whether nothing is blocked; an import applies everything or nothing
 * @param applied whether it was applied
 */
public record TransferPlan(
        String sourceInstance,
        Instant exportedAt,
        boolean applicable,
        boolean applied,
        List<TransferItem> items) {
}
