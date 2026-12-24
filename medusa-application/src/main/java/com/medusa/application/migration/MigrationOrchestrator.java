package com.medusa.application.migration;

import com.medusa.core.instance.InstanceProperties;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.output.MigrateResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Component;

/**
 * Runs all Flyway migrations at startup, one namespace at a time: core first, then
 * modules in dependency order. A failed migration stops the application, so every module of a
 * running instance has its tables. {@link MigrationOrchestratorDetector} makes database users such as JPA
 * wait for this bean. It depends on {@link InstanceProperties} so that an instance with a missing or
 * invalid identity fails before its database is changed.
 */
@Component
class MigrationOrchestrator implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(MigrationOrchestrator.class);

    private final InstanceProperties instance;
    private final DataSource dataSource;
    private final ModuleMigrationDescriptors modules;
    private final ResourceLoader resourceLoader;

    MigrationOrchestrator(
            InstanceProperties instance,
            DataSource dataSource,
            ModuleMigrationDescriptors modules,
            ResourceLoader resourceLoader) {
        this.instance = instance;
        this.dataSource = dataSource;
        this.modules = modules;
        this.resourceLoader = resourceLoader;
    }

    @Override
    public void afterPropertiesSet() {
        log.info("Running migrations for instance {}", instance.id());
        modules.namespaces().forEach(this::migrate);
    }

    private void migrate(MigrationNamespace namespace) {
        MigrateResult result = Flyway.configure(resourceLoader.getClassLoader())
                .dataSource(dataSource)
                .locations(namespace.location())
                .failOnMissingLocations(true)
                .table(namespace.historyTable())
                // The schema already holds core's tables when a module first migrates. Without a
                // baseline Flyway would refuse; version 0 keeps the module's V1 from being skipped.
                .baselineOnMigrate(!namespace.isCore())
                .baselineVersion("0")
                // A database started at the same moment, as after a reboot, may need a while before it
                // answers: try again for about 40 seconds (waits of 1, 2, 4, then 5 seconds) before failing.
                .connectRetries(10)
                .connectRetriesInterval(5)
                .load()
                .migrate();
        log.info("Migrated namespace {}: {} migration(s) applied, schema version {}",
                namespace.id(),
                result.migrationsExecuted,
                result.targetSchemaVersion == null ? result.initialSchemaVersion : result.targetSchemaVersion);
    }
}
