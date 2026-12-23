package com.medusa.modules.workflow.api;

import java.util.Map;
import java.util.UUID;

/**
 * Asks for a record to be approved.
 *
 * @param subjectType a {@link WorkflowSubject} key
 * @param reference what people call the record, such as its number
 * @param facts the record's values that the flow may look at, by fact key: numbers as
 *     {@link java.math.BigDecimal}, texts as strings, booleans, dates as {@link java.time.LocalDate}
 */
public record ApprovalRequest(String subjectType, UUID subjectId, String reference, Map<String, Object> facts) {
}
