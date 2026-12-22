package com.medusa.core.metadata.service;

import com.medusa.contracts.metadata.CustomizableEntities;
import com.medusa.contracts.metadata.CustomizableEntity;
import com.medusa.core.modules.InvalidModuleException;
import com.medusa.core.modules.service.InstalledModules;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/** The records of installed modules that may have custom fields, read once at start-up. */
@Component
public class CustomizableEntityRegistry {

    /** An entity and the module that owns it. */
    public record Owned(CustomizableEntity entity, CustomizableEntities owner) {
    }

    private final Map<String, Owned> byKey;

    @Autowired
    CustomizableEntityRegistry(ObjectProvider<CustomizableEntities> owners, InstalledModules installed) {
        this(owners.stream().toList(), installed);
    }

    CustomizableEntityRegistry(List<CustomizableEntities> owners, InstalledModules installed) {
        Map<String, Owned> found = new TreeMap<>();
        for (CustomizableEntities owner : owners) {
            if (installed.find(owner.moduleId()).isEmpty()) {
                throw new InvalidModuleException("Custom fields are declared for a module that is not installed: "
                        + owner.moduleId());
            }
            for (CustomizableEntity entity : owner.entities()) {
                if (found.put(entity.key(), new Owned(entity, owner)) != null) {
                    throw new InvalidModuleException("Two modules declare the customizable entity " + entity.key());
                }
            }
        }
        byKey = Collections.unmodifiableMap(found);
    }

    public Optional<Owned> find(String entityKey) {
        return Optional.ofNullable(entityKey).map(byKey::get);
    }

    /** Ordered by key. */
    public Collection<Owned> all() {
        return byKey.values();
    }
}
