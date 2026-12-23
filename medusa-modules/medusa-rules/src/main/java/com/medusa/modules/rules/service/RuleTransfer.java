package com.medusa.modules.rules.service;

import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.contracts.transfer.TransferableConfiguration;
import com.medusa.modules.rules.RulesModule;
import com.medusa.modules.rules.api.RuleActionType;
import com.medusa.modules.rules.api.RulePoint;
import com.medusa.modules.rules.condition.Condition;
import com.medusa.modules.rules.condition.ConditionJson;
import com.medusa.modules.rules.dto.RuleRequest;
import com.medusa.modules.rules.dto.RuleUpdate;
import com.medusa.modules.rules.entity.Rule;
import com.medusa.modules.rules.repository.RuleRepository;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Business rules in the configuration package (decision 54), named by key, switched on or off as
 * they were exported. Importing a changed rule switches it off, changes it and switches it back on
 * when it should be, through the same checks as by hand.
 */
@Component
class RuleTransfer implements TransferableConfiguration {

    private static final Pattern KEY = Pattern.compile("[a-z0-9][a-z0-9-]{0,59}");
    private static final Set<String> FIELDS = Set.of("key", "name", "description", "point", "priority", "active",
            "condition", "action", "role", "message");

    private final RuleRepository rules;
    private final RuleService service;
    private final Points points;

    RuleTransfer(RuleRepository rules, RuleService service, Points points) {
        this.rules = rules;
        this.service = service;
        this.points = points;
    }

    @Override
    public String moduleId() {
        return RulesModule.ID;
    }

    @Override
    public String kind() {
        return "rules.rule";
    }

    @Override
    public String permission() {
        return RulesModule.MANAGE;
    }

    @Override
    public List<Map<String, Object>> export(UUID organizationId) {
        return rules.findByOrganizationIdOrderByPointAscPriorityAscKeyAsc(organizationId).stream().map(rule -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", rule.getKey());
            item.put("name", rule.getName());
            item.put("description", rule.getDescription());
            item.put("point", rule.getPoint());
            item.put("priority", rule.getPriority());
            item.put("active", rule.isActive());
            item.put("condition", rule.getCondition() == null ? null : ConditionJson.map(rule.getCondition()));
            item.put("action", rule.getAction().name());
            item.put("role", rule.getRole());
            item.put("message", rule.getMessage());
            return item;
        }).toList();
    }

    @Override
    public List<Planned> plan(AuthenticatedUser caller, List<Map<String, Object>> items) {
        UUID organizationId = caller.organizationId();
        List<Planned> planned = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        // Which active rule holds each priority at a point once the package is in.
        Map<String, String> holders = new HashMap<>();
        Set<String> imported = new HashSet<>();
        items.forEach(item -> {
            if (item.get("key") instanceof String key) {
                imported.add(key);
            }
        });
        List<UUID> changedActive = new ArrayList<>();
        boolean[] switchedOff = new boolean[1];
        Runnable switchOff = () -> {
            if (!switchedOff[0]) {
                switchedOff[0] = true;
                changedActive.forEach(id -> service.deactivate(caller, id));
            }
        };
        for (Map<String, Object> item : items) {
            String key = text(item.get("key"));
            String name = text(item.get("name"));
            String label = "Rule · " + (name == null ? key : name);
            String description = text(item.get("description"));
            String message = text(item.get("message"));
            RuleActionType action = action(item.get("action"));
            Integer priority = item.get("priority") instanceof Number number && number.doubleValue() % 1 == 0
                    ? number.intValue() : null;
            if (!FIELDS.containsAll(item.keySet()) || key == null || !KEY.matcher(key).matches() || name == null
                    || name.isBlank() || name.length() > 100 || (description != null && description.length() > 500)
                    || message == null || message.isBlank() || message.length() > 300 || action == null
                    || priority == null || priority < 1 || priority > 1000
                    || !(item.get("active") instanceof Boolean active) || !(item.get("point") instanceof String point)
                    || (item.get("role") != null && !(item.get("role") instanceof String))
                    || (item.get("condition") != null && !(item.get("condition") instanceof Map<?, ?>))) {
                planned.add(Planned.blocked(label, "The rule is not in the expected form."));
                continue;
            }
            if (!seen.add(key)) {
                planned.add(Planned.blocked(label, "The package has this rule twice."));
                continue;
            }
            Optional<RulePoint> found = points.find(point);
            if (found.isEmpty()) {
                planned.add(Planned.blocked(label, "No active module here checks rules at " + point + "."));
                continue;
            }
            Condition condition;
            try {
                condition = item.get("condition") == null ? null
                        : ConditionJson.read(ConditionJson.write(item.get("condition")));
            } catch (RuntimeException e) {
                planned.add(Planned.blocked(label, "The rule's condition is not in the expected form."));
                continue;
            }
            RuleService.Checked checked = service.check(organizationId, found.get(), condition, action,
                    text(item.get("role")));
            if (!checked.problems().isEmpty()) {
                planned.add(Planned.blocked(label, String.join(" ", checked.problems())));
                continue;
            }
            if (active) {
                String slot = point + "|" + priority;
                String holder = holders.computeIfAbsent(slot, ignored -> rules
                        .findByOrganizationIdAndPointAndActiveTrue(organizationId, point).stream()
                        .filter(other -> other.getPriority() == priority && !imported.contains(other.getKey()))
                        .map(Rule::getKey).findFirst().orElse(null));
                if (holder != null && !holder.equals(key)) {
                    planned.add(Planned.blocked(label, "The active rule " + holder + " here has priority " + priority
                            + " at this point too."));
                    continue;
                }
                holders.put(slot, key);
            }
            String stripped = name.strip();
            String note = description == null || description.isBlank() ? null : description.strip();
            String text = message.strip();
            Optional<Rule> existing = rules.findByOrganizationIdAndKey(organizationId, key);
            if (existing.isEmpty()) {
                planned.add(new Planned(label, Action.CREATE, active ? "Switched on" : "Switched off", () -> {
                    switchOff.run();
                    UUID id = service.create(caller, new RuleRequest(key, stripped, note, point, priority, condition,
                            action, checked.role(), text)).id();
                    if (active) {
                        service.activate(caller, id);
                    }
                }));
                continue;
            }
            Rule rule = existing.get();
            if (!rule.getPoint().equals(point)) {
                planned.add(Planned.blocked(label, "The rule here is checked at another point."));
                continue;
            }
            boolean same = rule.getName().equals(stripped) && Objects.equals(rule.getDescription(), note)
                    && rule.getPriority() == priority && rule.getAction() == action
                    && Objects.equals(rule.getRole(), checked.role()) && rule.getMessage().equals(text)
                    && Objects.equals(ConditionJson.write(service.check(organizationId, found.get(),
                            ConditionJson.read(rule.getCondition()), rule.getAction(), rule.getRole()).condition()),
                            ConditionJson.write(checked.condition()));
            if (same && rule.isActive() == active) {
                planned.add(Planned.unchanged(label));
                continue;
            }
            UUID id = rule.getId();
            if (rule.isActive()) {
                changedActive.add(id);
            }
            planned.add(new Planned(label, Action.UPDATE, same ? (active ? "Switched on" : "Switched off")
                    : "Changed, and " + (active ? "switched on" : "switched off"), () -> {
                        // Every changed rule is switched off before any is switched on, so priorities can swap.
                        switchOff.run();
                        if (!same) {
                            service.update(caller, id, new RuleUpdate(stripped, note, priority, condition, action,
                                    checked.role(), text));
                        }
                        if (active) {
                            service.activate(caller, id);
                        }
                    }));
        }
        return planned;
    }

    private static RuleActionType action(Object value) {
        if (value instanceof String text) {
            for (RuleActionType type : RuleActionType.values()) {
                if (type.name().equals(text)) {
                    return type;
                }
            }
        }
        return null;
    }

    private static String text(Object value) {
        return value instanceof String text ? text : null;
    }
}
