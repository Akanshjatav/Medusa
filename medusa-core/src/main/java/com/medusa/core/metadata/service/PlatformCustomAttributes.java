package com.medusa.core.metadata.service;

import com.medusa.contracts.metadata.CustomAttributes;
import com.medusa.contracts.metadata.CustomFieldDefinition;
import com.medusa.contracts.metadata.CustomizableEntity;
import com.medusa.contracts.metadata.InvalidCustomAttributesException;
import com.medusa.core.metadata.repository.CustomFieldStore;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The platform's {@link CustomAttributes}. It needs no permission: the module has checked the caller. */
@Service
class PlatformCustomAttributes implements CustomAttributes {

    private final CustomizableEntityRegistry registry;
    private final CustomFieldStore store;

    PlatformCustomAttributes(CustomizableEntityRegistry registry, CustomFieldStore store) {
        this.registry = registry;
        this.store = store;
    }

    @Override
    @Transactional(readOnly = true)
    public List<CustomFieldDefinition> published(String entityKey) {
        entity(entityKey);
        return store.published(entityKey, false).stream().map(CustomFieldStore.Version::definition).toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<String, Object> apply(String entityKey, Map<String, Object> stored, Map<String, Object> submitted) {
        CustomizableEntity entity = entity(entityKey);
        List<CustomFieldDefinition> fields = store.published(entityKey, true).stream()
                .map(CustomFieldStore.Version::definition).toList();
        Set<String> keys = fields.stream().map(CustomFieldDefinition::key).collect(Collectors.toSet());
        List<String> problems = new ArrayList<>();
        for (String key : submitted.keySet()) {
            if (entity.systemFields().contains(key)) {
                problems.add(key + " is controlled by the system and cannot be set as a custom field.");
            } else if (!keys.contains(key)) {
                problems.add(key + " is not a custom field of " + entity.label() + ".");
            }
        }
        Map<String, Object> result = new LinkedHashMap<>(stored);
        keys.forEach(result::remove);
        for (CustomFieldDefinition field : fields) {
            try {
                Object value = field.check(submitted.get(field.key()));
                if (value != null) {
                    result.put(field.key(), value);
                } else if (field.required()) {
                    problems.add(field.label() + " is required.");
                }
            } catch (IllegalArgumentException exception) {
                problems.add(exception.getMessage());
            }
        }
        if (!problems.isEmpty()) {
            throw new InvalidCustomAttributesException(problems);
        }
        return result;
    }

    private CustomizableEntity entity(String entityKey) {
        return registry.find(entityKey).orElseThrow(() ->
                new IllegalArgumentException("No module declares the customizable entity " + entityKey)).entity();
    }
}
