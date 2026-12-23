package com.medusa.modules.rules.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.contracts.security.Directory;
import com.medusa.modules.rules.RulesModule;
import com.medusa.modules.rules.api.RuleActionType;
import com.medusa.modules.rules.api.RuleFact;
import com.medusa.modules.rules.api.RuleFactType;
import com.medusa.modules.rules.api.RulePoint;
import com.medusa.modules.rules.condition.Condition;
import com.medusa.modules.rules.condition.ConditionCheck;
import com.medusa.modules.rules.condition.ConditionJson;
import com.medusa.modules.rules.condition.Conditions;
import com.medusa.modules.rules.domain.RuleEvent;
import com.medusa.modules.rules.dto.PageResponse;
import com.medusa.modules.rules.dto.PointResponse;
import com.medusa.modules.rules.dto.RuleHistoryItem;
import com.medusa.modules.rules.dto.RuleRequest;
import com.medusa.modules.rules.dto.RuleResponse;
import com.medusa.modules.rules.dto.RuleUpdate;
import com.medusa.modules.rules.dto.TryResponse;
import com.medusa.modules.rules.entity.Rule;
import com.medusa.modules.rules.entity.RuleHistoryEntry;
import com.medusa.modules.rules.repository.RuleHistoryRepository;
import com.medusa.modules.rules.repository.RuleRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Business rules (decision 53). A rule is made switched off and changes only while it is; switching
 * it on checks again that its point, condition and role still fit, and that no active rule at the
 * point has its priority. Every event is kept in the rule's history with the rule as it was then.
 */
@Service
public class RuleService {

    private final RuleRepository rules;
    private final RuleHistoryRepository history;
    private final Points points;
    private final Directory directory;
    private final AuditRecorder audit;
    private final Clock clock;

    RuleService(RuleRepository rules, RuleHistoryRepository history, Points points, Directory directory,
            AuditRecorder audit, Clock clock) {
        this.rules = rules;
        this.history = history;
        this.points = points;
        this.directory = directory;
        this.audit = audit;
        this.clock = clock;
    }

    /** Where rules can be made now: the points of active modules. */
    @PreAuthorize("hasAuthority('" + RulesModule.READ + "')")
    public List<PointResponse> points() {
        return points.available().stream().map(point -> new PointResponse(point.key(), point.name(),
                point.moduleId(), point.facts(), point.actions())).toList();
    }

    @PreAuthorize("hasAuthority('" + RulesModule.READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<RuleResponse> list(AuthenticatedUser caller, int page, int size, String point, Boolean active) {
        return PageResponse.from(rules.search(caller.organizationId(), point, active,
                PageRequest.of(page, size, Sort.by("point", "priority", "key"))), this::response);
    }

    @PreAuthorize("hasAuthority('" + RulesModule.READ + "')")
    @Transactional(readOnly = true)
    public RuleResponse get(AuthenticatedUser caller, UUID id) {
        return response(find(caller, id));
    }

    @PreAuthorize("hasAuthority('" + RulesModule.READ + "')")
    @Transactional(readOnly = true)
    public List<RuleHistoryItem> history(AuthenticatedUser caller, UUID id) {
        Rule rule = find(caller, id);
        List<RuleHistoryEntry> entries = history.findByOrganizationIdAndRuleIdOrderByCreatedAtAscIdAsc(
                caller.organizationId(), rule.getId());
        Map<UUID, String> names = directory.usernames(entries.stream().map(RuleHistoryEntry::getActorId)
                .collect(Collectors.toSet()));
        return entries.stream().map(entry -> new RuleHistoryItem(entry.getEvent(),
                names.getOrDefault(entry.getActorId(), "unknown"), entry.getCreatedAt(),
                ConditionJson.map(entry.getSnapshot()))).toList();
    }

    /** Whether the rule's condition holds for the facts given. Changes nothing. */
    @PreAuthorize("hasAuthority('" + RulesModule.READ + "')")
    @Transactional(readOnly = true)
    public TryResponse tryWith(AuthenticatedUser caller, UUID id, Map<String, Object> facts) {
        Rule rule = find(caller, id);
        RulePoint point = points.describe(rule.getPoint()).orElseThrow(() -> invalid("The rule's point is unknown."));
        return new TryResponse(Conditions.holds(ConditionJson.read(rule.getCondition()), facts, types(point)));
    }

    @PreAuthorize("hasAuthority('" + RulesModule.MANAGE + "')")
    @Transactional
    public RuleResponse create(AuthenticatedUser caller, RuleRequest request) {
        RulePoint point = points.find(request.point())
                .orElseThrow(() -> invalid("There is no rule point '" + request.point() + "' in an active module."));
        if (rules.existsByOrganizationIdAndKey(caller.organizationId(), request.key())) {
            throw conflict("Another rule has the key '" + request.key() + "'.");
        }
        Instant now = clock.instant();
        Rule rule = new Rule(caller.organizationId(), request.key(), point.key(), caller.id(), now);
        describe(rule, point, request.name(), request.description(), request.priority(), request.condition(),
                request.action(), request.role(), request.message(), caller, now);
        try {
            rule = rules.saveAndFlush(rule);
        } catch (DataIntegrityViolationException e) {
            throw conflict("Another rule has the key '" + request.key() + "'.");
        }
        record(caller, rule, RuleEvent.CREATED, now);
        return response(rule);
    }

    @PreAuthorize("hasAuthority('" + RulesModule.MANAGE + "')")
    @Transactional
    public RuleResponse update(AuthenticatedUser caller, UUID id, RuleUpdate request) {
        Rule rule = lock(caller, id);
        if (rule.isActive()) {
            throw conflict("Switch the rule off before changing it.");
        }
        RulePoint point = points.find(rule.getPoint())
                .orElseThrow(() -> invalid("The rule's point is not in an active module."));
        Instant now = clock.instant();
        describe(rule, point, request.name(), request.description(), request.priority(), request.condition(),
                request.action(), request.role(), request.message(), caller, now);
        rule = rules.saveAndFlush(rule);
        record(caller, rule, RuleEvent.CHANGED, now);
        return response(rule);
    }

    @PreAuthorize("hasAuthority('" + RulesModule.MANAGE + "')")
    @Transactional
    public RuleResponse activate(AuthenticatedUser caller, UUID id) {
        Rule rule = lock(caller, id);
        if (rule.isActive()) {
            return response(rule);
        }
        RulePoint point = points.find(rule.getPoint())
                .orElseThrow(() -> invalid("The rule's point is not in an active module."));
        // Checked again: the facts of a point and the roles of the organization can change.
        List<String> problems = new ArrayList<>();
        if (rule.getCondition() != null) {
            ConditionCheck.check(ConditionJson.read(rule.getCondition()), facts(point), problems);
        }
        if (rule.getRole() != null && !directory.roleExists(rule.getOrganizationId(), rule.getRole())) {
            problems.add("There is no role '" + rule.getRole() + "'.");
        }
        if (!problems.isEmpty()) {
            throw invalid(String.join(" ", problems));
        }
        if (rules.existsByOrganizationIdAndPointAndPriorityAndActiveTrueAndIdNot(rule.getOrganizationId(),
                rule.getPoint(), rule.getPriority(), rule.getId())) {
            throw conflict("Another active rule at this point has priority " + rule.getPriority() + ".");
        }
        Instant now = clock.instant();
        rule.switchTo(true, caller.id(), now);
        try {
            rule = rules.saveAndFlush(rule);
        } catch (DataIntegrityViolationException e) {
            throw conflict("Another active rule at this point has priority " + rule.getPriority() + ".");
        }
        record(caller, rule, RuleEvent.ACTIVATED, now);
        return response(rule);
    }

    @PreAuthorize("hasAuthority('" + RulesModule.MANAGE + "')")
    @Transactional
    public RuleResponse deactivate(AuthenticatedUser caller, UUID id) {
        Rule rule = lock(caller, id);
        if (!rule.isActive()) {
            return response(rule);
        }
        Instant now = clock.instant();
        rule.switchTo(false, caller.id(), now);
        rule = rules.saveAndFlush(rule);
        record(caller, rule, RuleEvent.DEACTIVATED, now);
        return response(rule);
    }

    /** Only a switched-off rule. Its history stays. */
    @PreAuthorize("hasAuthority('" + RulesModule.MANAGE + "')")
    @Transactional
    public void delete(AuthenticatedUser caller, UUID id) {
        Rule rule = lock(caller, id);
        if (rule.isActive()) {
            throw conflict("Switch the rule off before deleting it.");
        }
        record(caller, rule, RuleEvent.DELETED, clock.instant());
        rules.delete(rule);
    }

    private void describe(Rule rule, RulePoint point, String name, String description, int priority,
            Condition condition, RuleActionType action, String role, String message, AuthenticatedUser caller,
            Instant now) {
        Checked checked = check(caller.organizationId(), point, condition, action, role);
        if (!checked.problems().isEmpty()) {
            throw invalid(String.join(" ", checked.problems()));
        }
        rule.describe(name.strip(), description == null || description.isBlank() ? null : description.strip(),
                priority, ConditionJson.write(checked.condition()), action, checked.role(), message.strip(),
                caller.id(), now);
    }

    /** A rule's condition and role in their fixed forms, and what is wrong with them. */
    record Checked(Condition condition, String role, List<String> problems) {
    }

    Checked check(UUID organizationId, RulePoint point, Condition condition, RuleActionType action, String role) {
        List<String> problems = new ArrayList<>();
        Condition fixed = condition == null ? null : ConditionCheck.check(condition, facts(point), problems);
        if (action == null) {
            problems.add("Choose what the rule does.");
        } else if (!point.actions().contains(action)) {
            problems.add("This point cannot " + describe(action) + ".");
        }
        String code = role == null || role.isBlank() ? null : role.strip().toLowerCase(Locale.ROOT);
        if (action == RuleActionType.REQUIRE_ROLE && code == null) {
            problems.add("Name the role the rule asks for.");
        } else if (action != RuleActionType.REQUIRE_ROLE && code != null) {
            problems.add("Only a rule that asks for a role names one.");
        } else if (code != null && !directory.roleExists(organizationId, code)) {
            problems.add("There is no role '" + code + "'.");
        }
        return new Checked(fixed, code, problems);
    }

    private static String describe(RuleActionType action) {
        return switch (action) {
            case REFUSE -> "refuse";
            case REQUIRE_ROLE -> "ask for a role";
        };
    }

    private void record(AuthenticatedUser caller, Rule rule, RuleEvent event, Instant now) {
        Map<String, Object> snapshot = new LinkedHashMap<>();
        snapshot.put("key", rule.getKey());
        snapshot.put("name", rule.getName());
        snapshot.put("description", rule.getDescription());
        snapshot.put("point", rule.getPoint());
        snapshot.put("priority", rule.getPriority());
        snapshot.put("active", rule.isActive());
        snapshot.put("condition", rule.getCondition() == null ? null : ConditionJson.read(rule.getCondition()));
        snapshot.put("action", rule.getAction());
        snapshot.put("role", rule.getRole());
        snapshot.put("message", rule.getMessage());
        history.saveAndFlush(new RuleHistoryEntry(rule.getOrganizationId(), rule.getId(), rule.getKey(), event,
                ConditionJson.write(snapshot), caller.id(), now));
        audit.record(caller, "rules.rule." + event.name().toLowerCase(Locale.ROOT), "rule:" + rule.getId(),
                rule.getKey());
    }

    private RuleResponse response(Rule rule) {
        RulePoint point = points.describe(rule.getPoint()).orElse(null);
        return new RuleResponse(rule.getId(), rule.getKey(), rule.getName(), rule.getDescription(), rule.getPoint(),
                point == null ? rule.getPoint() : point.name(), points.find(rule.getPoint()).isPresent(),
                rule.getPriority(), rule.isActive(), ConditionJson.read(rule.getCondition()), rule.getAction(),
                rule.getRole(), rule.getMessage(), rule.getCreatedAt(), rule.getUpdatedAt());
    }

    static Map<String, RuleFact> facts(RulePoint point) {
        return point.facts().stream().collect(Collectors.toMap(RuleFact::key, Function.identity()));
    }

    static Map<String, RuleFactType> types(RulePoint point) {
        return point.facts().stream().collect(Collectors.toMap(RuleFact::key, RuleFact::type));
    }

    private Rule find(AuthenticatedUser caller, UUID id) {
        return rules.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rule not found."));
    }

    private Rule lock(AuthenticatedUser caller, UUID id) {
        return rules.lockByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Rule not found."));
    }

    private static ResponseStatusException invalid(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }

    private static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
