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
}
