package com.medusa.modules.rules.dto;

import com.medusa.modules.rules.domain.RuleEvent;
import java.time.Instant;
import java.util.Map;

/** @param rule the rule as it was after the event */
public record RuleHistoryItem(RuleEvent event, String actor, Instant at, Map<String, Object> rule) {
}
