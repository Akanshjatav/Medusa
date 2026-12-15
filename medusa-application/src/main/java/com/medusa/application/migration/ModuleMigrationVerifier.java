package com.medusa.application.migration;

import com.medusa.contracts.module.ModuleDependency;
import com.medusa.core.modules.InvalidModuleException;
import com.medusa.core.modules.ModuleDeclaration;
import com.medusa.core.modules.service.InstalledModules;
import java.util.Collection;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

/**
 * Stops startup unless each module's migration descriptor matches its {@code PlatformModule}. This
 * runs before modules are registered, but after migrations, because the beans may need the database.
 */
@Component
class ModuleMigrationVerifier implements InitializingBean {

    private final InstalledModules installed;
    private final ModuleMigrationDescriptors descriptors;

    ModuleMigrationVerifier(InstalledModules installed, ModuleMigrationDescriptors descriptors) {
        this.installed = installed;
        this.descriptors = descriptors;
    }

    @Override
    public void afterPropertiesSet() {
        verify(installed.all(), descriptors.inDependencyOrder());
    }

    static void verify(Collection<ModuleDeclaration> modules, Collection<ModuleMigrationDescriptor> descriptors) {
        Map<String, Set<String>> described = new TreeMap<>();
        descriptors.forEach(descriptor -> described.put(descriptor.moduleId(), descriptor.dependsOn()));
        for (ModuleDeclaration module : modules) {
            String id = module.descriptor().id();
            Set<String> declared = module.dependencies().stream()
                    .map(ModuleDependency::moduleId)
                    .collect(Collectors.toSet());
            Set<String> dependsOn = described.remove(id);
            if (dependsOn == null) {
                throw new InvalidModuleException("Module " + id + " has no META-INF/medusa/module.properties");
            }
            if (!dependsOn.equals(declared)) {
                throw new InvalidModuleException("Module " + id + " depends on " + declared
                        + " in its PlatformModule, but on " + dependsOn + " in module.properties");
            }
        }
        if (!described.isEmpty()) {
            throw new InvalidModuleException(
                    "These modules have a module.properties file but no PlatformModule bean: " + described.keySet());
        }
    }
}
