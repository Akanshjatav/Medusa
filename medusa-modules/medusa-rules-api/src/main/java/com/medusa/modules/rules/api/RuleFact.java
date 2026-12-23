package com.medusa.modules.rules.api;

/** Something rules at a point may look at, such as an order's total. */
public record RuleFact(String key, String label, RuleFactType type) {
}
