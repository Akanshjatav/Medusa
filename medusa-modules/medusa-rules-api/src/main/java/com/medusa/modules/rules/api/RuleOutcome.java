package com.medusa.modules.rules.api;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/** The active rules at a point whose conditions held, in their order. */
public record RuleOutcome(List<RuleMatch> matches) {

    public static final RuleOutcome NONE = new RuleOutcome(List.of());

    /** The first refusal, which the module shows when it refuses. */
    public Optional<RuleMatch> refusal() {
        return matches.stream().filter(match -> match.action() == RuleActionType.REFUSE).findFirst();
    }

    /** Every role required; all of them are needed. */
    public Set<String> requiredRoles() {
        return matches.stream().filter(match -> match.action() == RuleActionType.REQUIRE_ROLE)
                .map(RuleMatch::role).collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    }
}
