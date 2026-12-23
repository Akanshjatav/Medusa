package com.medusa.modules.rules.api;

/**
 * A rule whose condition held.
 *
 * @param role the role code of a {@link RuleActionType#REQUIRE_ROLE} rule; null otherwise
 * @param message the rule's message, safe to show to the user
 */
public record RuleMatch(String ruleKey, RuleActionType action, String role, String message) {
}
