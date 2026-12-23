package com.medusa.modules.planning.dto;

import java.util.List;
import java.util.UUID;

/** The draft requisition made, and the suggestions it holds. */
public record ReorderResponse(UUID requisitionId, String requisitionNumber, List<Suggestion> lines) {
}
