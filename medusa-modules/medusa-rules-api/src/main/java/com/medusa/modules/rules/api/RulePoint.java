package com.medusa.modules.rules.api;

import java.util.List;
import java.util.Set;

/**
 * A moment in a module where rules are checked, such as submitting a purchase order.
 *
 * @param key permanent, starting with the owning module's name, such as {@code procurement.purchase-order.submit}
 * @param moduleId the module that checks it; rules at the point apply only while it is active
 * @param actions what the module does with a matching rule; others cannot be chosen
 */
public record RulePoint(String key, String moduleId, String name, List<RuleFact> facts,
        Set<RuleActionType> actions) {
}
