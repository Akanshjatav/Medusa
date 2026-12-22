package com.medusa.modules.inventory.entity;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Custom values as JSON. Numbers come back as {@link BigDecimal}, as the platform checks them, so a
 * decimal never passes through a double.
 */
@Converter
public class CustomAttributesConverter implements AttributeConverter<Map<String, Object>, String> {

    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .build();

    @Override
    public String convertToDatabaseColumn(Map<String, Object> values) {
        return JSON.writeValueAsString(values == null ? Map.of() : values);
    }

    @Override
    public Map<String, Object> convertToEntityAttribute(String json) {
        Map<String, Object> values = new LinkedHashMap<>();
        if (json != null) {
            JSON.readValue(json, new TypeReference<Map<String, Object>>() { }).forEach((key, value) ->
                    values.put(key, value instanceof Number number ? new BigDecimal(number.toString()) : value));
        }
        return values;
    }
}
