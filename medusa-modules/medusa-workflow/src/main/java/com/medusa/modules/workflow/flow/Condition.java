package com.medusa.modules.workflow.flow;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;

/**
 * When a step applies. Exactly one form is used: {@code all} (every condition holds), {@code any}
 * (one holds), or a comparison of the record's {@code fact} with a {@code value}. A comparison on a
 * fact the record did not give is false.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record Condition(List<Condition> all, List<Condition> any, String fact, Operator operator, Object value) {
}
