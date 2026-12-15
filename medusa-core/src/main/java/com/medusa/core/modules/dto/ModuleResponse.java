package com.medusa.core.modules.dto;

import com.medusa.core.modules.entity.ActivationStatus;
import com.medusa.core.modules.entity.RegisteredModule;
import com.medusa.core.modules.entity.RegistrationStatus;
import java.time.Instant;
import java.util.List;

/**
 * @param id the module's permanent identifier, such as {@code medusa-sample}
 * @param dependencies identifiers of the modules it needs
 */
public record ModuleResponse(
        String id,
        String name,
        String description,
        String version,
        RegistrationStatus registrationStatus,
        ActivationStatus activationStatus,
        List<String> dependencies,
        Instant createdAt,
        Instant updatedAt) {

    public static ModuleResponse from(RegisteredModule module, List<String> dependencies) {
        return new ModuleResponse(
                module.getModuleId(),
                module.getName(),
                module.getDescription(),
                module.getVersion(),
                module.getRegistrationStatus(),
                module.getActivationStatus(),
                dependencies,
                module.getCreatedAt(),
                module.getUpdatedAt());
    }
}
