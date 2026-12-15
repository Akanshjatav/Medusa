package com.medusa.core.modules.service;

import com.medusa.contracts.module.ModuleDependency;
import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authorization.service.PermissionRegistrar;
import com.medusa.core.authorization.service.PlatformRoleSynchronizer;
import com.medusa.core.modules.ModuleDeclaration;
import com.medusa.core.modules.entity.RegisteredModule;
import com.medusa.core.modules.entity.RegisteredModuleDependency;
import com.medusa.core.modules.repository.RegisteredModuleDependencyRepository;
import com.medusa.core.modules.repository.RegisteredModuleRepository;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * At every startup, brings the stored modules in line with the installed ones. It never activates
 * a module. It deactivates a module that is no longer installed, and any module that needs it.
 * Safe to repeat.
 */
@Component
@Order(PlatformRoleSynchronizer.ORDER + 1)
class ModuleSynchronizer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(ModuleSynchronizer.class);

    private final InstalledModules installed;
    private final RegisteredModuleRepository modules;
    private final RegisteredModuleDependencyRepository dependencies;
    private final PermissionRegistrar permissions;
    private final AuditService audit;

    ModuleSynchronizer(
            InstalledModules installed,
            RegisteredModuleRepository modules,
            RegisteredModuleDependencyRepository dependencies,
            PermissionRegistrar permissions,
            AuditService audit) {
        this.installed = installed;
        this.modules = modules;
        this.dependencies = dependencies;
        this.permissions = permissions;
        this.audit = audit;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        Map<String, RegisteredModule> registered = modules.lockAll().stream()
                .collect(Collectors.toMap(RegisteredModule::getModuleId, Function.identity()));
        for (ModuleDeclaration declaration : installed.all()) {
            RegisteredModule module = registered.computeIfAbsent(
                    declaration.descriptor().id(), id -> register(declaration));
            module.synchronize(declaration.descriptor());
            synchronizeDependencies(module, declaration);
            declaration.permissions().forEach(
                    permission -> permissions.register(permission.key(), permission.description()));
        }
        registered.values().stream()
                .filter(module -> module.isInstalled() && installed.find(module.getModuleId()).isEmpty())
                .forEach(this::markMissing);
        deactivateModulesWithInactiveDependencies(registered);
        log.info("Installed modules: {}", installed.all().stream()
                .map(module -> module.descriptor().id() + " " + module.descriptor().version()).toList());
    }

    private RegisteredModule register(ModuleDeclaration declaration) {
        RegisteredModule module = modules.save(new RegisteredModule(declaration.descriptor()));
        audit.record("module.registered", null, null, ModuleLifecycleService.target(module), null);
        return module;
    }

    private void synchronizeDependencies(RegisteredModule module, ModuleDeclaration declaration) {
        Set<String> declared = declaration.dependencies().stream()
                .map(ModuleDependency::moduleId)
                .collect(Collectors.toSet());
        List<RegisteredModuleDependency> stored = dependencies.findByModule(module);
        dependencies.deleteAll(stored.stream()
                .filter(dependency -> !declared.contains(dependency.getDependsOnModuleId()))
                .toList());
        stored.forEach(dependency -> declared.remove(dependency.getDependsOnModuleId()));
        declared.forEach(id -> dependencies.save(new RegisteredModuleDependency(module, id)));
    }

    private void markMissing(RegisteredModule module) {
        boolean wasActive = module.isActive();
        module.markMissing();
        log.warn("Module {} is no longer installed", module.getModuleId());
        if (wasActive) {
            recordDeactivation(module, "no longer installed");
        }
    }

    /** Repeats until nothing changes, because deactivating one module can affect the next. */
    private void deactivateModulesWithInactiveDependencies(Map<String, RegisteredModule> registered) {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (ModuleDeclaration declaration : installed.all()) {
                RegisteredModule module = registered.get(declaration.descriptor().id());
                boolean satisfied = declaration.dependencies().stream()
                        .map(dependency -> registered.get(dependency.moduleId()))
                        .allMatch(dependency -> dependency != null && dependency.isActive());
                if (module.isActive() && !satisfied) {
                    module.deactivate();
                    log.warn("Module {} was deactivated: a module it needs is not active", module.getModuleId());
                    recordDeactivation(module, "a required module is not active");
                    changed = true;
                }
            }
        }
    }

    private void recordDeactivation(RegisteredModule module, String reason) {
        audit.record("module.deactivated", null, null, ModuleLifecycleService.target(module), reason);
    }
}
