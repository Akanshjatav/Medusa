package com.medusa.modules.rules.dto;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/** Facts to try a rule with, by fact key. */
public record TryRequest(@NotNull Map<String, Object> facts) {
}
