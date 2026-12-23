package com.medusa.modules.rules.condition;

import com.medusa.modules.rules.api.RuleFactType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Decides whether a condition holds for the facts at a point. Only compares; never runs anything.
 * The same language as workflow conditions (decision 49), kept apart so the modules stay apart.
 */
public final class Conditions {

    private Conditions() {
    }

    /**
     * @param types the type of each fact the point declares
     */
    public static boolean holds(Condition condition, Map<String, Object> facts, Map<String, RuleFactType> types) {
        if (condition == null) {
            return true;
        }
        if (condition.all() != null) {
            return condition.all().stream().allMatch(member -> holds(member, facts, types));
        }
        if (condition.any() != null) {
            return condition.any().stream().anyMatch(member -> holds(member, facts, types));
        }
        RuleFactType type = types.get(condition.fact());
        Object actual = type == null || facts.get(condition.fact()) == null ? null
                : ConditionCheck.value(type, facts.get(condition.fact()));
        if (actual == null) {
            return false;
        }
        if (condition.operator() == Operator.IN) {
            return condition.value() instanceof List<?> values
                    && values.stream().anyMatch(value -> compare(type, actual, value) == 0);
        }
        Integer compared = compare(type, actual, condition.value());
        if (compared == null) {
            return false;
        }
        return switch (condition.operator()) {
            case EQ -> compared == 0;
            case NE -> compared != 0;
            case GT -> compared > 0;
            case GE -> compared >= 0;
            case LT -> compared < 0;
            case LE -> compared <= 0;
            case IN -> throw new IllegalStateException();
        };
    }

    /** Below, at or above zero as for {@link Comparable}; for texts and yes/no only 0 or 1. Null when it cannot compare. */
    private static Integer compare(RuleFactType type, Object actual, Object expected) {
        Object other = expected == null ? null : ConditionCheck.value(type, expected);
        if (other == null) {
            return null;
        }
        return switch (type) {
            case NUMBER -> ((BigDecimal) actual).compareTo((BigDecimal) other);
            case DATE -> ((String) actual).compareTo((String) other);
            case TEXT, BOOLEAN -> Objects.equals(actual, other) ? 0 : 1;
        };
    }
}
