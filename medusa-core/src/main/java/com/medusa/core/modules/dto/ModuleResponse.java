package com.medusa.core.modules.dto;

import com.medusa.core.modules.entity.ActivationStatus;
import com.medusa.core.modules.entity.RegisteredModule;
import com.medusa.core.modules.entity.RegistrationStatus;
import java.time.Instant;
import java.util.List;

/**
 * @param id the module's permanent identifier, such as {@code medusa-sample}
 * @param dependencies identifiers of the modules it needs
 * @param neededBy identifiers of the modules that need it
 */
public record ModuleResponse(
        String id,
        String name,
        String description,
        String version,
        RegistrationStatus registrationStatus,
        ActivationStatus activationStatus,
        List<String> dependencies,
        List<String> neededBy,
        Instant createdAt,
        Instant updatedAt) {

    public static ModuleResponse from(
            RegisteredModule module, List<String> dependencies, List<String> neededBy) {
        return new ModuleResponse(
                module.getModuleId(),
                module.getName(),
                module.getDescription(),
                module.getVersion(),
                module.getRegistrationStatus(),
                module.getActivationStatus(),
                dependencies,
                neededBy,
                module.getCreatedAt(),
                module.getUpdatedAt());
    }
}
