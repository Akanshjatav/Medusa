package com.medusa.modules.rules.condition;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * When a rule matches. Exactly one form is used: {@code all} (every condition holds), {@code any}
 * (one holds), or a comparison of a {@code fact} at the point with a {@code value}. A comparison on a
 * fact that was not given is false.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Condition(List<Condition> all, List<Condition> any, String fact, Operator operator, Object value) {
}
