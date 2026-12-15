package com.medusa.core.modules.service;

import com.medusa.contracts.module.ModuleDependency;
import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.modules.ActivationCheck;
import com.medusa.core.modules.ModuleDeclaration;
import com.medusa.core.modules.dto.ModuleResponse;
import com.medusa.core.modules.entity.RegisteredModule;
import com.medusa.core.modules.entity.RegisteredModuleDependency;
import com.medusa.core.modules.repository.RegisteredModuleDependencyRepository;
import com.medusa.core.modules.repository.RegisteredModuleRepository;
import com.medusa.core.security.CurrentUser;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Lists modules and turns them on and off for the whole instance. Activation only changes state:
 * it runs no migrations, and deactivation deletes no data.
 */
@Service
public class ModuleLifecycleService {

    private final InstalledModules installed;
    private final RegisteredModuleRepository modules;
    private final RegisteredModuleDependencyRepository dependencies;
    private final List<ActivationCheck> checks;
    private final AuditService audit;

    ModuleLifecycleService(
            InstalledModules installed,
            RegisteredModuleRepository modules,
            RegisteredModuleDependencyRepository dependencies,
            List<ActivationCheck> checks,
            AuditService audit) {
        this.installed = installed;
        this.modules = modules;
        this.dependencies = dependencies;
        this.checks = checks;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.MODULE_READ + "')")
    @Transactional(readOnly = true)
    public List<ModuleResponse> list() {
        Map<String, List<String>> dependencyIds = dependencyIds();
        return modules.findAllByOrderByModuleId().stream()
                .map(module -> ModuleResponse.from(
                        module, dependencyIds.getOrDefault(module.getModuleId(), List.of())))
                .toList();
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.MODULE_ACTIVATE + "')")
    @Transactional
    public ModuleResponse activate(CurrentUser caller, String moduleId) {
        Map<String, RegisteredModule> all = lockAll();
        RegisteredModule module = find(all, moduleId);
        if (!module.isInstalled()) {
            throw new ApiException(HttpStatus.CONFLICT, "MODULE_NOT_INSTALLED",
                    "This module is not part of the running application.");
        }
        ModuleDeclaration declaration = installed.find(moduleId).orElseThrow();
        List<String> unmet = declaration.dependencies().stream()
                .map(ModuleDependency::moduleId)
                .filter(id -> !all.containsKey(id) || !all.get(id).isActive())
                .sorted()
                .toList();
        if (!unmet.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "MODULE_DEPENDENCIES_INACTIVE",
                    "This module needs these modules to be active: " + String.join(", ", unmet) + ".");
        }
        for (ActivationCheck check : checks) {
            check.check(declaration).ifPresent(problem -> {
                throw new ApiException(HttpStatus.CONFLICT, problem.code(), problem.message());
            });
        }
        if (!module.isActive()) {
            module.activate();
            record(caller, "module.activated", module);
        }
        return describe(module);
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.MODULE_DEACTIVATE + "')")
    @Transactional
    public ModuleResponse deactivate(CurrentUser caller, String moduleId) {
        Map<String, RegisteredModule> all = lockAll();
        RegisteredModule module = find(all, moduleId);
        List<String> activeDependents = dependencies.findAllWithModules().stream()
                .filter(dependency -> dependency.getDependsOnModuleId().equals(moduleId))
                .map(RegisteredModuleDependency::getModule)
                .filter(RegisteredModule::isActive)
                .map(RegisteredModule::getModuleId)
                .sorted()
                .toList();
        if (!activeDependents.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "MODULE_HAS_ACTIVE_DEPENDENTS",
                    "These active modules need this one: " + String.join(", ", activeDependents) + ".");
        }
        if (module.isActive()) {
            module.deactivate();
            record(caller, "module.deactivated", module);
        }
        return describe(module);
    }

    static String target(RegisteredModule module) {
        return "module:" + module.getModuleId();
    }

    private Map<String, RegisteredModule> lockAll() {
        return modules.lockAll().stream()
                .collect(Collectors.toMap(RegisteredModule::getModuleId, Function.identity()));
    }

    private static RegisteredModule find(Map<String, RegisteredModule> all, String moduleId) {
        RegisteredModule module = all.get(moduleId);
        if (module == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "MODULE_NOT_FOUND", "There is no such module.");
        }
        return module;
    }

    private ModuleResponse describe(RegisteredModule module) {
        modules.flush();
        return ModuleResponse.from(module, dependencyIds().getOrDefault(module.getModuleId(), List.of()));
    }

    private Map<String, List<String>> dependencyIds() {
        return dependencies.findAllWithModules().stream().collect(Collectors.groupingBy(
                dependency -> dependency.getModule().getModuleId(),
                Collectors.mapping(RegisteredModuleDependency::getDependsOnModuleId, Collectors.toList())));
    }

    private void record(CurrentUser caller, String action, RegisteredModule module) {
        audit.record(action, caller.id(), caller.organizationId(), target(module), null);
    }
}
