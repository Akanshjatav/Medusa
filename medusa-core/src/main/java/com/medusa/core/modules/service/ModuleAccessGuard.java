package com.medusa.core.modules.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.modules.entity.ActivationStatus;
import com.medusa.core.modules.repository.RegisteredModuleRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * Decides whether a module may be used right now. It reads the current state on every call, so
 * deactivation takes effect at once. If activation per organization is added, it belongs here.
 */
@Service
public class ModuleAccessGuard implements ModuleStatus {

    private final InstalledModules installed;
    private final RegisteredModuleRepository modules;

    ModuleAccessGuard(InstalledModules installed, RegisteredModuleRepository modules) {
        this.installed = installed;
        this.modules = modules;
    }

    /** True when the module is part of this build, registered and active. */
    @Override
    public boolean isActive(String moduleId) {
        return installed.find(moduleId).isPresent()
                && modules.existsByModuleIdAndActivationStatus(moduleId, ActivationStatus.ACTIVE);
    }

    /** Responds with 403 {@code MODULE_INACTIVE} unless the module is active. */
    public void requireActive(String moduleId) {
        if (!isActive(moduleId)) {
            throw new ApiException(
                    HttpStatus.FORBIDDEN, "MODULE_INACTIVE", "The module " + moduleId + " is not active.");
        }
    }
}
