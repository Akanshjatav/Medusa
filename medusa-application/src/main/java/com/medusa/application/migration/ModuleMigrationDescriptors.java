package com.medusa.application.migration;

import com.medusa.core.modules.InvalidModuleException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.PropertiesLoaderUtils;
import org.springframework.stereotype.Component;

/** The migration descriptors of all modules on the classpath, checked against each other. */
@Component
class ModuleMigrationDescriptors {

    private static final String FILES = "classpath*:META-INF/medusa/module.properties";

    private final Map<String, ModuleMigrationDescriptor> inOrder = new LinkedHashMap<>();

    @Autowired
    ModuleMigrationDescriptors(ResourceLoader resourceLoader) {
        this(read(resourceLoader));
    }

    ModuleMigrationDescriptors(List<ModuleMigrationDescriptor> descriptors) {
        Map<String, ModuleMigrationDescriptor> byId = new TreeMap<>();
        for (ModuleMigrationDescriptor descriptor : descriptors) {
            if (byId.put(descriptor.moduleId(), descriptor) != null) {
                throw new InvalidModuleException(
                        "Two migration descriptors have the same module ID: " + descriptor.moduleId());
            }
        }
        byId.keySet().forEach(id -> addAfterDependencies(id, byId, new HashSet<>()));
        requireSeparateNamespaces();
    }

    /** Each module comes after the modules it depends on; otherwise they are ordered by ID. */
    Collection<ModuleMigrationDescriptor> inDependencyOrder() {
        return inOrder.values();
    }

    /** Core first, then every module that has tables, in dependency order. */
    List<MigrationNamespace> namespaces() {
        List<MigrationNamespace> namespaces = new ArrayList<>(List.of(MigrationNamespace.CORE));
        inOrder.values().stream()
                .map(ModuleMigrationDescriptor::namespace)
                .flatMap(Optional::stream)
                .forEach(namespaces::add);
        return namespaces;
    }

    /** A dependency that is not installed is skipped: it prevents activation, not startup. */
    private void addAfterDependencies(String id, Map<String, ModuleMigrationDescriptor> byId, Set<String> path) {
        ModuleMigrationDescriptor descriptor = byId.get(id);
        if (descriptor == null || inOrder.containsKey(id)) {
            return;
        }
        if (!path.add(id)) {
            throw new InvalidModuleException("Migration descriptors depend on each other in a circle, including " + id);
        }
        descriptor.dependsOn().forEach(dependency -> addAfterDependencies(dependency, byId, path));
        inOrder.put(id, descriptor);
    }

    private void requireSeparateNamespaces() {
        Set<String> used = new HashSet<>();
        for (MigrationNamespace namespace : namespaces()) {
            if (!used.add(namespace.location()) || !used.add(namespace.historyTable())) {
                throw new InvalidModuleException("Module " + namespace.id()
                        + " uses a migration location or history table that is already taken");
            }
        }
    }

    private static List<ModuleMigrationDescriptor> read(ResourceLoader resourceLoader) {
        try {
            Resource[] files = new PathMatchingResourcePatternResolver(resourceLoader).getResources(FILES);
            return Arrays.stream(files).map(ModuleMigrationDescriptors::read).toList();
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private static ModuleMigrationDescriptor read(Resource file) {
        try {
            return ModuleMigrationDescriptor.from(
                    PropertiesLoaderUtils.loadProperties(file), file.getDescription());
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
