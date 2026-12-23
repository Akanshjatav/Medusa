package com.medusa.modules.workflow.flow;

import com.medusa.contracts.security.Directory;
import com.medusa.modules.workflow.api.FactDefinition;
import com.medusa.modules.workflow.api.FactType;
import com.medusa.modules.workflow.api.WorkflowSubject;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Checks a flow's steps against the kind of record they approve and the people they name, and
 * returns them in a fixed form: numbers as decimals, dates and texts as strings. Nothing in a flow is
 * run as code; conditions only compare facts the owning module declared.
 */
@Component
public class FlowValidator {

    public static final int MOST_STEPS = 20;
    static final int MOST_COMPARISONS = 20;
    static final int DEEPEST = 3;
    static final int MOST_LISTED = 50;

    private static final Set<Operator> ORDERED = EnumSet.allOf(Operator.class);
    private static final Set<Operator> UNORDERED = EnumSet.of(Operator.EQ, Operator.NE, Operator.IN);
    private static final Set<Operator> YES_NO = EnumSet.of(Operator.EQ, Operator.NE);

    private final Directory directory;

    FlowValidator(Directory directory) {
        this.directory = directory;
    }

    /**
     * @param publishing true when the steps are about to be published, which needs at least one step
     * @throws InvalidFlowException with every problem found
     */
    public List<FlowStep> check(UUID organizationId, WorkflowSubject subject, List<FlowStep> steps,
            boolean publishing) {
        List<String> problems = new ArrayList<>();
        List<FlowStep> fixed = new ArrayList<>();
        if (steps.isEmpty() && publishing) {
            problems.add("A flow needs at least one step to be published.");
        }
        if (steps.size() > MOST_STEPS) {
            problems.add("A flow can have at most " + MOST_STEPS + " steps.");
        }
        Map<String, FactDefinition> facts = subject.facts().stream()
                .collect(Collectors.toMap(FactDefinition::key, Function.identity()));
        Set<String> keys = new HashSet<>();
        for (int i = 0; i < steps.size(); i++) {
            FlowStep step = steps.get(i);
            String where = "Step " + (i + 1) + ": ";
            if (!keys.add(step.key())) {
                problems.add(where + "the key '" + step.key() + "' is used by an earlier step.");
            }
            List<Assignee> assignees = List.copyOf(new LinkedHashSet<>(step.assignees().stream()
                    .map(FlowValidator::fixed).toList()));
            for (Assignee assignee : assignees) {
                exists(organizationId, assignee, where, problems);
            }
            Condition condition = step.condition() == null ? null
                    : condition(step.condition(), facts, where, problems, new int[1], 1);
            Deadline deadline = step.deadline();
            if (deadline != null) {
                if (deadline.action() == OverdueAction.ESCALATE && deadline.escalateTo() == null) {
                    problems.add(where + "escalating needs someone to escalate to.");
                } else if (deadline.action() == OverdueAction.REJECT && deadline.escalateTo() != null) {
                    problems.add(where + "a step that rejects when late escalates to no one.");
                } else if (deadline.escalateTo() != null) {
                    Assignee to = fixed(deadline.escalateTo());
                    exists(organizationId, to, where, problems);
                    deadline = new Deadline(deadline.hours(), deadline.action(), to);
                }
            }
            fixed.add(new FlowStep(step.key(), step.name().strip(), step.approval(), assignees, condition, deadline));
        }
        if (!problems.isEmpty()) {
            throw new InvalidFlowException(problems);
        }
        return List.copyOf(fixed);
    }

    private static Assignee fixed(Assignee assignee) {
        return new Assignee(assignee.type(), assignee.type() == AssigneeType.USER
                ? assignee.value().strip().toLowerCase(java.util.Locale.ROOT) : assignee.value().strip());
    }

    private void exists(UUID organizationId, Assignee assignee, String where, List<String> problems) {
        if (assignee.type() == AssigneeType.ROLE && !directory.roleExists(organizationId, assignee.value())) {
            problems.add(where + "there is no role '" + assignee.value() + "'.");
        }
        if (assignee.type() == AssigneeType.USER && directory.userId(organizationId, assignee.value()).isEmpty()) {
            problems.add(where + "there is no active user '" + assignee.value() + "' in the organization.");
        }
    }

    private static Condition condition(Condition condition, Map<String, FactDefinition> facts, String where,
            List<String> problems, int[] comparisons, int depth) {
        boolean group = condition.all() != null || condition.any() != null;
        boolean comparison = condition.fact() != null || condition.operator() != null || condition.value() != null;
        if ((condition.all() != null && condition.any() != null) || group == comparison) {
            problems.add(where + "each condition is either a list under 'all' or 'any', or one comparison.");
            return condition;
        }
        if (group) {
            List<Condition> members = condition.all() != null ? condition.all() : condition.any();
            if (depth >= DEEPEST) {
                problems.add(where + "conditions can be nested at most " + DEEPEST + " deep.");
                return condition;
            }
            if (members.isEmpty()) {
                problems.add(where + "a list of conditions cannot be empty.");
                return condition;
            }
            List<Condition> fixed = new ArrayList<>();
            for (Condition member : members) {
                if (member == null) {
                    problems.add(where + "a list of conditions has an empty entry.");
                    continue;
                }
                fixed.add(condition(member, facts, where, problems, comparisons, depth + 1));
            }
            return condition.all() != null ? new Condition(fixed, null, null, null, null)
                    : new Condition(null, fixed, null, null, null);
        }
        if (++comparisons[0] == MOST_COMPARISONS + 1) {
            problems.add(where + "a condition can make at most " + MOST_COMPARISONS + " comparisons.");
        }
        FactDefinition fact = condition.fact() == null ? null : facts.get(condition.fact());
        if (fact == null) {
            problems.add(where + "this kind of record has no fact '" + condition.fact() + "'.");
            return condition;
        }
        if (condition.operator() == null) {
            problems.add(where + "the comparison of '" + fact.key() + "' needs an operator.");
            return condition;
        }
        Set<Operator> allowed = switch (fact.type()) {
            case NUMBER, DATE -> ORDERED;
            case TEXT -> UNORDERED;
            case BOOLEAN -> YES_NO;
        };
        if (!allowed.contains(condition.operator())) {
            problems.add(where + "'" + fact.key() + "' cannot be compared with " + condition.operator() + ".");
            return condition;
        }
        Object value;
        if (condition.operator() == Operator.IN) {
            if (!(condition.value() instanceof List<?> listed) || listed.isEmpty() || listed.size() > MOST_LISTED) {
                problems.add(where + "IN needs a list of 1 to " + MOST_LISTED + " values.");
                return condition;
            }
            List<Object> values = new ArrayList<>();
            for (Object each : listed) {
                values.add(value(fact, each, where, problems));
            }
            value = values;
        } else {
            value = value(fact, condition.value(), where, problems);
        }
        return new Condition(null, null, fact.key(), condition.operator(), value);
    }

    private static Object value(FactDefinition fact, Object value, String where, List<String> problems) {
        Object fixed = value(fact.type(), value);
        if (fixed == null) {
            problems.add(where + "'" + fact.key() + "' is compared with a value that is not a "
                    + fact.type().name().toLowerCase(java.util.Locale.ROOT) + ".");
            return value;
        }
        return fixed;
    }

    /** The value in its fixed form, or null when it does not fit the type. */
    public static Object value(FactType type, Object value) {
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
