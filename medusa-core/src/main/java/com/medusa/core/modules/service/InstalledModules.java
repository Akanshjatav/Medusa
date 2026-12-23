package com.medusa.core.modules.service;

import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ModuleDependency;
import com.medusa.contracts.module.NavigationDefinition;
import com.medusa.contracts.module.PermissionDefinition;
import com.medusa.contracts.module.PlatformModule;
import com.medusa.core.modules.InvalidModuleException;
import com.medusa.core.modules.ModuleDeclaration;
import com.medusa.core.modules.ModuleVersion;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The modules compiled into this build, found as Spring beans. The application does not start if
 * their declarations are invalid or contradict each other. A dependency that is not installed is
 * not an error here; it only prevents activation.
 */
@Component
public class InstalledModules {

    private final Map<String, ModuleDeclaration> byId;

    @Autowired
    InstalledModules(ObjectProvider<PlatformModule> modules) {
        this(modules.stream().toList());
    }

    InstalledModules(List<PlatformModule> modules) {
        Map<String, ModuleDeclaration> found = new TreeMap<>();
        for (PlatformModule module : modules) {
            ModuleDeclaration declaration = ModuleDeclaration.of(module);
            if (found.put(declaration.descriptor().id(), declaration) != null) {
                throw new InvalidModuleException(
                        "Two installed modules have the same ID: " + declaration.descriptor().id());
            }
        }
        this.byId = Collections.unmodifiableMap(found);
        requireUniqueAcrossModules("permission", ModuleDeclaration::permissions, PermissionDefinition::key);
        requireUniqueAcrossModules("route", ModuleDeclaration::navigation, NavigationDefinition::routeKey);
        requireUniqueAcrossModules(
                "configuration", ModuleDeclaration::configurations, ConfigurationDefinition::key);
        requireNoCycles();
        requireFittingVersions();
    }

    /** All installed modules, ordered by ID. */
    public Collection<ModuleDeclaration> all() {
        return byId.values();
    }

    public Optional<ModuleDeclaration> find(String moduleId) {
        return Optional.ofNullable(byId.get(moduleId));
    }

    private <T> void requireUniqueAcrossModules(
            String what, Function<ModuleDeclaration, List<T>> definitions, Function<T, String> key) {
        Map<String, String> owners = new HashMap<>();
        for (ModuleDeclaration module : byId.values()) {
            for (T definition : definitions.apply(module)) {
                String owner = owners.put(key.apply(definition), module.descriptor().id());
                if (owner != null) {
                    throw new InvalidModuleException("Modules " + owner + " and " + module.descriptor().id()
                            + " declare the same " + what + " key: " + key.apply(definition));
                }
            }
        }
    }

    /** A dependency that is installed must be a version the module works with. */
    private void requireFittingVersions() {
        for (ModuleDeclaration module : byId.values()) {
            for (ModuleDependency dependency : module.dependencies()) {
                ModuleDeclaration other = byId.get(dependency.moduleId());
                if (other == null || dependency.minimumVersion() == null) {
                    continue;
                }
                String version = other.descriptor().version();
                if (!ModuleVersion.parse(version).fits(ModuleVersion.parse(dependency.minimumVersion()))) {
                    throw new InvalidModuleException("Module " + module.descriptor().id() + " needs "
                            + dependency.moduleId() + " " + ModuleVersion.describeMinimum(dependency.minimumVersion())
                            + ", but " + dependency.moduleId() + " " + version + " is installed.");
                }
            }
        }
    }

    private void requireNoCycles() {
        Set<String> finished = new HashSet<>();
        for (String moduleId : byId.keySet()) {
            visit(moduleId, new HashSet<>(), finished);
        }
    }

    private void visit(String moduleId, Set<String> path, Set<String> finished) {
        ModuleDeclaration module = byId.get(moduleId);
        if (module == null || finished.contains(moduleId)) {
            return;
        }
        if (!path.add(moduleId)) {
            throw new InvalidModuleException("Modules depend on each other in a circle, including " + moduleId);
        }
        for (ModuleDependency dependency : module.dependencies()) {
            visit(dependency.moduleId(), path, finished);
        }
        finished.add(moduleId);
    }
}
