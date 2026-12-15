package com.medusa.application.migration;

/**
 * An independently versioned set of Flyway migrations. Each namespace has its own location and
 * history table, so core and every module can number their migrations from V1.
 */
record MigrationNamespace(String id, String location, String historyTable) {

    static final MigrationNamespace CORE = new MigrationNamespace(
            "medusa-core", "classpath:db/migration/core", "flyway_schema_history_core");

    boolean isCore() {
        return equals(CORE);
    }
}
