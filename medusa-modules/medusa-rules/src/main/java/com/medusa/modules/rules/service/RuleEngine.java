package com.medusa.modules.rules.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.modules.rules.RulesModule;
import com.medusa.modules.rules.api.BusinessRules;
import com.medusa.modules.rules.api.RuleFactType;
import com.medusa.modules.rules.api.RuleMatch;
import com.medusa.modules.rules.api.RuleOutcome;
import com.medusa.modules.rules.api.RulePoint;
import com.medusa.modules.rules.condition.ConditionCheck;
import com.medusa.modules.rules.condition.ConditionJson;
import com.medusa.modules.rules.condition.Conditions;
import com.medusa.modules.rules.entity.Rule;
import com.medusa.modules.rules.repository.RuleRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks the active rules at a point in priority order (decision 53). It reads and compares only:
 * it never changes anything and never calls a module, so a rule cannot set off another check.
 */
@Service
class RuleEngine implements BusinessRules {

    private final RuleRepository rules;
    private final Points points;
    private final ModuleStatus modules;

    RuleEngine(RuleRepository rules, Points points, ModuleStatus modules) {
        this.rules = rules;
        this.points = points;
        this.modules = modules;
    }

    @Override
    @Transactional(readOnly = true, propagation = Propagation.SUPPORTS)
    public RuleOutcome check(UUID organizationId, String point, Map<String, Object> facts) {
        RulePoint known = points.describe(point)
                .orElseThrow(() -> new IllegalArgumentException("Unknown rule point " + point));
        Map<String, RuleFactType> types = RuleService.types(known);
        for (Map.Entry<String, Object> fact : facts.entrySet()) {
            RuleFactType type = types.get(fact.getKey());
            if (type == null) {
                throw new IllegalArgumentException("Rule point " + point + " has no fact " + fact.getKey());
            }
            if (fact.getValue() != null && ConditionCheck.value(type, fact.getValue()) == null) {
                throw new IllegalArgumentException("Fact " + fact.getKey() + " at " + point + " is not a " + type);
            }
        }
        if (!modules.isActive(RulesModule.ID) || !modules.isActive(known.moduleId())) {
            return RuleOutcome.NONE;
        }
        List<Rule> active = rules.findByOrganizationIdAndPointAndActiveTrueOrderByPriorityAscKeyAsc(organizationId,
                point);
        List<RuleMatch> matches = active.stream()
                .filter(rule -> known.actions().contains(rule.getAction()))
                .filter(rule -> Conditions.holds(ConditionJson.read(rule.getCondition()), facts, types))
                .map(rule -> new RuleMatch(rule.getKey(), rule.getAction(), rule.getRole(), rule.getMessage()))
                .toList();
        return matches.isEmpty() ? RuleOutcome.NONE : new RuleOutcome(matches);
    }
}
