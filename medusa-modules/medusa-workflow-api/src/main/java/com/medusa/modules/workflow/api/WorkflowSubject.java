package com.medusa.modules.workflow.api;

import java.util.List;

/**
 * A kind of record that can need approval, such as a purchase order.
 *
 * @param key permanent, starting with the owning module's name, such as {@code procurement.purchase-order}
 * @param name plural, such as {@code Purchase orders}
 * @param moduleId the module that owns these records; flows for them work only while it is active
 */
public record WorkflowSubject(String key, String moduleId, String name, List<FactDefinition> facts) {
}
