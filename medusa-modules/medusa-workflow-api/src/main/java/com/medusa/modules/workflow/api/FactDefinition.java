package com.medusa.modules.workflow.api;

/**
 * Something a flow may look at in a record, such as an order's total.
 *
 * @param key permanent, such as {@code total}
 */
public record FactDefinition(String key, String label, FactType type) {
}
