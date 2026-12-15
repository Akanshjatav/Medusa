package com.medusa.application.migration;

import com.medusa.core.modules.InvalidModuleException;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

/**
 * What a module says about its migrations in {@code META-INF/medusa/module.properties}. Every
 * module ships this file, because migrations run before any {@code PlatformModule} bean exists.
 * A module without tables leaves out {@code migrationLocation} and {@code historyTable}.
 *
 * @param namespace empty when the module has no tables
 */
record ModuleMigrationDescriptor(String moduleId, Optional<MigrationNamespace> namespace, Set<String> dependsOn) {

    private static final Set<String> KEYS = Set.of("moduleId", "migrationLocation", "historyTable", "dependsOn");

    /** One folder directly under db/migration. Flyway also reads subfolders, so nesting could overlap. */
    private static final Pattern LOCATION = Pattern.compile("classpath:db/migration/[a-z0-9][a-z0-9_-]*");

    /** Leaves room for the index suffixes that Flyway adds, within PostgreSQL's 63 characters. */
    private static final Pattern HISTORY_TABLE = Pattern.compile("flyway_schema_history_[a-z0-9_]{1,35}");

    /** @param source where the properties come from, for error messages */
    static ModuleMigrationDescriptor from(Properties properties, String source) {
        for (String key : properties.stringPropertyNames()) {
            require(KEYS.contains(key), source, "has an unknown key: " + key);
        }
        String moduleId = value(properties, "moduleId");
        String location = value(properties, "migrationLocation");
        String historyTable = value(properties, "historyTable");
        require(!moduleId.isEmpty(), source, "has no moduleId");
        require(location.isEmpty() == historyTable.isEmpty(), source,
                "must set both migrationLocation and historyTable, or neither");

        Optional<MigrationNamespace> namespace = Optional.empty();
        if (!location.isEmpty()) {
            require(LOCATION.matcher(location).matches(), source,
                    "must have a migrationLocation like classpath:db/migration/sample, not " + location);
            require(HISTORY_TABLE.matcher(historyTable).matches(), source,
                    "must have a historyTable like flyway_schema_history_sample, not " + historyTable);
            namespace = Optional.of(new MigrationNamespace(moduleId, location, historyTable));
        }
        List<String> dependsOn = Pattern.compile(",").splitAsStream(value(properties, "dependsOn"))
                .map(String::strip)
                .filter(id -> !id.isEmpty())
                .toList();
        return new ModuleMigrationDescriptor(moduleId, namespace, new TreeSet<>(dependsOn));
    }

    private static String value(Properties properties, String key) {
        return properties.getProperty(key, "").strip();
    }

    private static void require(boolean condition, String source, String problem) {
        if (!condition) {
            throw new InvalidModuleException(source + " " + problem);
        }
    }
}
