package com.medusa.modules.rules.condition;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Conditions to and from the JSON kept in a rule. */
public final class ConditionJson {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private ConditionJson() {
    }

    public static String write(Object value) {
        return value == null ? null : JSON.writeValueAsString(value);
    }

    public static Condition read(String json) {
        return json == null ? null : JSON.readValue(json, Condition.class);
    }

    public static java.util.Map<String, Object> map(String json) {
        return JSON.readValue(json, new tools.jackson.core.type.TypeReference<java.util.Map<String, Object>>() { });
    }
}
