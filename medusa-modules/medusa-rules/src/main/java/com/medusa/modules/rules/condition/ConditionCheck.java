package com.medusa.modules.rules.condition;

import com.medusa.modules.rules.api.RuleFact;
import com.medusa.modules.rules.api.RuleFactType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Checks a condition against the facts a point declares and returns it in a fixed form: numbers as
 * decimals, dates and texts as strings. At most {@value #DEEPEST} deep and {@value #MOST_COMPARISONS}
 * comparisons.
 */
public final class ConditionCheck {

    static final int MOST_COMPARISONS = 20;
    static final int DEEPEST = 3;
    static final int MOST_LISTED = 50;

    private static final Set<Operator> ORDERED = EnumSet.allOf(Operator.class);
    private static final Set<Operator> UNORDERED = EnumSet.of(Operator.EQ, Operator.NE, Operator.IN);
    private static final Set<Operator> YES_NO = EnumSet.of(Operator.EQ, Operator.NE);

    private ConditionCheck() {
    }

    /** Adds every problem found to {@code problems}. */
    public static Condition check(Condition condition, Map<String, RuleFact> facts, List<String> problems) {
        return condition(condition, facts, problems, new int[1], 1);
    }

    static Condition condition(Condition condition, Map<String, RuleFact> facts,
            List<String> problems, int[] comparisons, int depth) {
        boolean group = condition.all() != null || condition.any() != null;
        boolean comparison = condition.fact() != null || condition.operator() != null || condition.value() != null;
        if ((condition.all() != null && condition.any() != null) || group == comparison) {
            problems.add("Each condition is either a list under 'all' or 'any', or one comparison.");
            return condition;
        }
        if (group) {
            List<Condition> members = condition.all() != null ? condition.all() : condition.any();
            if (depth >= DEEPEST) {
                problems.add("Conditions can be nested at most " + DEEPEST + " deep.");
                return condition;
            }
            if (members.isEmpty()) {
                problems.add("A list of conditions cannot be empty.");
                return condition;
            }
            List<Condition> fixed = new ArrayList<>();
            for (Condition member : members) {
                if (member == null) {
                    problems.add("A list of conditions has an empty entry.");
                    continue;
                }
                fixed.add(condition(member, facts, problems, comparisons, depth + 1));
            }
            return condition.all() != null ? new Condition(fixed, null, null, null, null)
                    : new Condition(null, fixed, null, null, null);
        }
        if (++comparisons[0] == MOST_COMPARISONS + 1) {
            problems.add("A condition can make at most " + MOST_COMPARISONS + " comparisons.");
        }
        RuleFact fact = condition.fact() == null ? null : facts.get(condition.fact());
        if (fact == null) {
            problems.add("The point has no fact '" + condition.fact() + "'.");
            return condition;
        }
        if (condition.operator() == null) {
            problems.add("The comparison of '" + fact.key() + "' needs an operator.");
            return condition;
        }
        Set<Operator> allowed = switch (fact.type()) {
            case NUMBER, DATE -> ORDERED;
            case TEXT -> UNORDERED;
            case BOOLEAN -> YES_NO;
        };
        if (!allowed.contains(condition.operator())) {
            problems.add("'" + fact.key() + "' cannot be compared with " + condition.operator() + ".");
            return condition;
        }
        Object value;
        if (condition.operator() == Operator.IN) {
            if (!(condition.value() instanceof List<?> listed) || listed.isEmpty() || listed.size() > MOST_LISTED) {
                problems.add("IN needs a list of 1 to " + MOST_LISTED + " values.");
                return condition;
            }
            List<Object> values = new ArrayList<>();
            for (Object each : listed) {
                values.add(value(fact, each, problems));
            }
            value = values;
        } else {
            value = value(fact, condition.value(), problems);
        }
        return new Condition(null, null, fact.key(), condition.operator(), value);
    }

    private static Object value(RuleFact fact, Object value, List<String> problems) {
        Object fixed = value(fact.type(), value);
        if (fixed == null) {
            problems.add("'" + fact.key() + "' is compared with a value that is not a "
                    + fact.type().name().toLowerCase(Locale.ROOT) + ".");
            return value;
        }
        return fixed;
    }

    /** The value in its fixed form, or null when it does not fit the type. */
    public static Object value(RuleFactType type, Object value) {
        return switch (type) {
            case NUMBER -> {
                if (value instanceof Number || value instanceof String) {
                    try {
                        yield new BigDecimal(value.toString().strip());
                    } catch (NumberFormatException e) {
                        yield null;
                    }
                }
                yield null;
            }
            case TEXT -> value instanceof String text && text.length() <= 200 ? text : null;
            case BOOLEAN -> value instanceof Boolean ? value : null;
            case DATE -> {
                if (value instanceof LocalDate date) {
                    yield date.toString();
                }
                if (value instanceof String text) {
                    try {
                        yield LocalDate.parse(text).toString();
                    } catch (DateTimeParseException e) {
                        yield null;
                    }
                }
                yield null;
            }
        };
    }
}
