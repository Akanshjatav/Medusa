package com.medusa.application.migration;

import java.util.Set;
import org.springframework.boot.sql.init.dependency.AbstractBeansOfTypeDatabaseInitializerDetector;

/**
 * Tells Spring Boot that {@link MigrationOrchestrator} initializes the database, so beans that need
 * the schema (JdbcClient, and the JPA EntityManagerFactory from Phase 2) are created after it.
 * Registered in {@code META-INF/spring.factories}.
 */
class MigrationOrchestratorDetector extends AbstractBeansOfTypeDatabaseInitializerDetector {

    @Override
    protected Set<Class<?>> getDatabaseInitializerBeanTypes() {
        return Set.of(MigrationOrchestrator.class);
    }
}
