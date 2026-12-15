# Compatibility contract

These rules are shared by MEDUSA V1 and V2. This file is the single source for them: later sessions read it instead of the copy in the V2 prompt. Copied from `docs/prompts/medusapromptv2-revised.md` (version 2.2) on 2026-12-15, in V2 Phase 0.

1. **Single platform foundation:** V2 reuses V1 `PlatformModule`, `ModuleDescriptor`, `ModuleRegistry`, `ModuleAccessGuard`, identity/security, organization context, permission registration, configuration definitions, navigation infrastructure, `FrontendModuleManifest`, compiled Angular route registry, and Flyway orchestration. Do not create parallel replacements.
2. **Stable identifiers:** Persisted module IDs, permission keys, configuration keys, and route keys must remain stable across compatible releases. Breaking changes require a documented migration.
3. **One module integration mechanism:** Every new compiled module declares its platform metadata and permissions, uses centralized activation/authorization, owns its migrations, and contributes Angular routes through the existing composition registry. No core source edits are allowed to integrate a new business module.
4. **Business-specific public APIs:** `medusa-contracts` holds *platform-wide* contracts only. A business module that exposes APIs to other modules may introduce a small separate Maven artifact such as `medusa-warehouse-api`, containing only published interfaces and DTOs. Consumers depend on that API artifact, not the provider's JPA entities, repositories, or internal implementation. Do not create business API artifacts speculatively in V1.
5. **Data ownership:** Modules own their tables and migrations. Other modules must not write those tables directly. Shared-database foreign keys crossing ownership boundaries require a documented deployment/migration contract.
6. **Flyway continuity:** V2 adds new module migration namespaces to the existing V1 orchestrator, preserving independent history tables and deterministic ordering. Do not introduce a second orchestrator or migrate old histories without a reviewed plan.
7. **Frontend continuity:** New module manifests are composed using the existing Angular registry; the shared shell does not import business-specific components. Only compiled, known route keys may resolve.
8. **Regression gate:** After each V2 module addition, run the relevant V1 regression suite for authentication, RBAC, organization isolation, sample module, discovery/activation, configuration, migrations, and navigation. A V2 increment is incomplete if it breaks V1.
9. **Compatibility decisions:** Inspect actual V1 implementation before extending it. Prefer backward-compatible changes; document any unavoidable break and migration/rollback strategy in `docs/ARCHITECTURE_DECISIONS.md` and progress in `docs/DEVELOPMENT_PROGRESS.md`.

### V1-to-V2 Reuse and Integration Gate

Before any new V2 module is considered complete:

- Verify reuse of V1 module contracts/registry/guard, identity, organization context, permissions, configuration, navigation, frontend manifest registry, and Flyway orchestrator.
- Follow the sample module's established backend and frontend integration pattern; adapt only through documented extension points.
- When Warehouse publishes `WarehouseLookup` or equivalent, put its interface and DTOs in `medusa-warehouse-api`, with `medusa-warehouse` implementing it and `medusa-inventory` depending on the API artifact. Do not put warehouse-specific contracts into platform-wide `medusa-contracts`.
- The Maven reactor and `medusa-application` compose API/provider/consumer artifacts; keep dependency direction acyclic and ensure core remains independent.
- Run the relevant V1 regression suite and document outcomes, especially when a module is activated/deactivated or a new migration namespace is added.

## How V1 meets it today

Checked in V2 Phase 0 on 2026-12-15.

| Rule | Where it stands |
| --- | --- |
| 1. Single foundation | `PlatformModule`, `ModuleDescriptor`, the registry, `ModuleAccessGuard`, `ConfigurationReader`, navigation, `FrontendModuleManifest` and the migration orchestrator exist and are used by `medusa-sample`. |
| 2. Stable identifiers | Module IDs, permission keys, setting keys and route keys are plain strings declared by each module. Nothing renames them. |
| 3. One integration mechanism | `medusa-sample` was added with no core change (V1 Phase 7). |
| 4. Business APIs | None exist yet. The first is `medusa-warehouse-api` in V2 Phase 1. |
| 5. Data ownership | Each module owns its migrations and tables. Module tables may reference `organizations.id` and `users.id` (core migrates first; decision 22). |
| 6. Flyway continuity | One orchestrator, one history table per namespace, core first, then modules in dependency order. |
| 7. Frontend continuity | Modules register through `modules.registry.ts`; unknown route keys are dropped. |
| 8. Regression gate | The suite is `mvnw verify` plus `npm test`; see the V1 regression checklist in `DEVELOPMENT_PROGRESS.md`. |
| 9. Compatibility decisions | Recorded in `ARCHITECTURE_DECISIONS.md`. |
