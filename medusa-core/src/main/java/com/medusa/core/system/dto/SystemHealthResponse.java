package com.medusa.core.system.dto;

import java.time.Instant;
import java.util.List;

/** @param status the worst status of the cards */
public record SystemHealthResponse(String status, Instant checkedAt, List<HealthCard> cards) {
}
