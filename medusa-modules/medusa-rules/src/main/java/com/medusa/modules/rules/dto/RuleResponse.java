package com.medusa.modules.rules.dto;

import com.medusa.modules.rules.api.RuleActionType;
import com.medusa.modules.rules.condition.Condition;
import java.time.Instant;
import java.util.UUID;

/** @param pointAvailable false while the point's module is inactive: the rule is then not checked */
public record RuleResponse(UUID id, String key, String name, String description, String point, String pointName,
        boolean pointAvailable, int priority, boolean active, Condition condition, RuleActionType action, String role,
        String message, Instant createdAt, Instant updatedAt) {
}
