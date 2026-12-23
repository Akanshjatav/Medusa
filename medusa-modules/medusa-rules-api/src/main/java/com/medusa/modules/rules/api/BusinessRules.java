package com.medusa.modules.rules.api;

import java.util.Map;
import java.util.UUID;

/**
 * Checks the organization's active rules at a point. Only compares the facts given with the rules'
 * conditions; it changes nothing and calls nothing, so a rule can never cause another check. The
 * module decides what a match means, and keeps its own hard rules whatever the rules say, also
 * when the rules module is switched off.
 */
public interface BusinessRules {

    /**
     * @param facts by fact key: numbers as {@link java.math.BigDecimal} or other numbers, texts as
     *     strings, booleans, dates as {@link java.time.LocalDate}; facts the point does not declare are refused
     * @return {@link RuleOutcome#NONE} when the rules module or the point's module is inactive
     * @throws IllegalArgumentException when the point is unknown or a fact does not fit it
     */
    RuleOutcome check(UUID organizationId, String point, Map<String, Object> facts);
}
