package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.domain.HistoryEvent;
import java.time.Instant;

/** @param actor the username of who did it */
public record HistoryItem(int sequence, HistoryEvent event, String stepKey, String actor, String comment,
        Instant at) {
}
