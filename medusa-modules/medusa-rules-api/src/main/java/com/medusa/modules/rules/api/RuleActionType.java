package com.medusa.modules.rules.api;

/**
 * The only things a rule can do. A point names which of them its module carries out. Nothing else
 * can be done by a rule: no code, no SQL, no call to another module.
 */
public enum RuleActionType {
    /** The action at the point is refused with the rule's message. */
    REFUSE,
    /** The action needs a person with a role, named by its code, as well as everything else it needs. */
    REQUIRE_ROLE
}
