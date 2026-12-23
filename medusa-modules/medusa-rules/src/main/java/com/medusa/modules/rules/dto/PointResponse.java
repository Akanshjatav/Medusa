package com.medusa.modules.rules.dto;

import com.medusa.modules.rules.api.RuleActionType;
import com.medusa.modules.rules.api.RuleFact;
import java.util.List;
import java.util.Set;

public record PointResponse(String key, String name, String moduleId, List<RuleFact> facts,
        Set<RuleActionType> actions) {
}
