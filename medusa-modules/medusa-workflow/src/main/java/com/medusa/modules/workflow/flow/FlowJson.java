package com.medusa.modules.workflow.flow;

import java.util.List;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** Steps to and from the JSON kept in a version. */
public final class FlowJson {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    private FlowJson() {
    }

    public static String write(List<FlowStep> steps) {
        return JSON.writeValueAsString(steps);
    }

    public static List<FlowStep> read(String json) {
        return JSON.readValue(json, new TypeReference<List<FlowStep>>() { });
    }

    /** Steps as plain JSON values, for moving them between installations. */
    public static List<Object> plain(List<FlowStep> steps) {
        return JSON.convertValue(steps, new TypeReference<List<Object>>() { });
    }

    /** @throws IllegalArgumentException when the value is not a list of steps */
    public static List<FlowStep> from(Object value) {
        try {
            return JSON.convertValue(value, new TypeReference<List<FlowStep>>() { });
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("The steps are not in the expected form", e);
        }
    }
}
