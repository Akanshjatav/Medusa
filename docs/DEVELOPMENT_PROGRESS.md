# Development progress

**Current:** V2, Phase 0 (V1 baseline review). Complete.
**Next:** V2 Phase 1, Step 1 (Warehouse backend), when requested. The steps are proposed below.

## V2 Phase 0: Baseline review and gap analysis

Done on 2026-12-15, following `docs/prompts/medusapromptv2-revised.md` (version 2.2). Both prompts are in `docs/prompts/` and `docs/roadmap/medusa-v2-later-phases.md` exists.

### V1 regression suite, run on 2026-12-15

| Suite | Result |
| --- | --- |
| `mvnw verify`, unit and architecture tests | 67 passed (contracts 25, core 29, application 13) |
| `mvnw verify`, integration tests on PostgreSQL 18.7 in Testcontainers | 48 passed: AuthenticationIT 9, ConfigurationIT 6, IdentityBootstrapIT 3, MedusaApplicationIT 1, ModuleAccessIT 4, ModuleMigrationIT 3, ModuleRegistryIT 4, SampleModuleIT 7, UserAdministrationIT 11 |
| `npm test` | 50 passed |
| `npm run build` | Passed |

This is the regression gate for every V2 step: authentication, RBAC, organization isolation, the sample module, discovery and activation, settings, migrations and navigation are all covered by the tests above.

Stack checked against the prompt: Java 21, Spring Boot 4.1.3, Angular 22.3, PostgreSQL 18.7. No upgrade is needed.

### What V2 can reuse as it is

- Module contracts, registry, activation guard (`@RequiresActiveModule`), permissions, navigation, settings (`ConfigurationReader`) and the frontend manifest registry. `medusa-sample` is the pattern.
- Module dependencies: activation needs active dependencies, deactivation is refused while dependents are active (`MODULE_HAS_ACTIVE_DEPENDENTS`), and migrations run in dependency order.
- Organization scoping through `AuthenticatedUser.organizationId()` in every query.
- `platform-administrator` receives every module permission automatically.
- Frontend list, record and form patterns (decision 23): search, sorting and paging in the address, record pages, `PageHeader`.

### Gaps, by priority

No blocker stops Phase 1. These need attention:

1. **Modules cannot write audit events.** `AuditService` is in core and modules may not use core. Phase 1 needs one: add a small `AuditRecorder` interface to `medusa-contracts`, implemented by core. `audit_events` has no module column; `action` (for example `warehouse.created`) and `target` carry it for now.
2. **No rule yet for one module using another.** `ArchitectureTest` forbids modules from using core, but says nothing about module-to-module use. Phase 1 adds the rule from decision 25.
3. **The project is not in Git.** There is no history to compare or roll back V2 changes. Recommended before Phase 1; the repository owner sets it up.
4. **Only administrators can use modules in practice.** There is no API to create roles (known limitation). Fine for development; needed before real users work with warehouses.
5. **Organizations have no time zone.** Phase 3 needs one for `posting_date`. Add it then, with a default.
6. **Not built yet, and not needed before their phase:** idempotency storage (Phase 4), domain events and outbox, module version constraints in `ModuleDependency`, metadata engine (Phase 6), configuration export and import (Phase 6).
7. Still open from V1: first-user bootstrap outside `dev`, login throttling, password change and reset.

### Decisions made in Phase 0

- Tenant is the instance; organization is the only boundary inside it (decision 24).
- How modules use each other through API artifacts (decision 25).
- `docs/COMPATIBILITY_CONTRACT.md` written; from now on it is the source of the cross-version rules.

### Proposed Phase 1: Warehouse master data

**Step 1, backend.**
- `medusa-contracts`: `AuditRecorder` (record an action, target and detail for the caller), implemented in core by `AuditService`.
- `medusa-modules/medusa-warehouse-api`: package `com.medusa.modules.warehouse.api` with `WarehouseLookup` and the record `WarehouseSummary(id, code, name, active)`. `WarehouseLookup.find(organizationId, warehouseId)` returns the summary or nothing; `requireActive(organizationId, warehouseId)` returns the summary or throws a published `WarehouseNotUsableException` with a reason (not found, inactive). Another organization's warehouse counts as not found.
- `medusa-modules/medusa-warehouse`: module `medusa-warehouse`, permissions `warehouse.warehouse.read` and `warehouse.warehouse.manage`, one menu entry. Table `warehouse_warehouses` (`id`, `organization_id`, `code`, `name`, `description`, `active`, `created_at`, `updated_at`, `created_by`), `UNIQUE (organization_id, code)`, codes stored upper case. Endpoints under `/api/v1/warehouse/warehouses`: list with search, sort and paging; read one; create; update name and description (the code stays fixed so references keep their meaning); activate; deactivate. Every change is audited.
- Tests: `WarehouseModuleIT` (create, list, search, update, activate, deactivate, duplicate code is 409, permissions, another organization sees nothing, inactive module is refused) and lookup tests (other organization and inactive warehouses are rejected). `ArchitectureTest`: modules reach other modules only through `..api..` packages; the API artifact uses only the JDK and contracts. The full V1 suite must still pass.

**Step 2, frontend.** `medusa-web/src/app/modules/warehouse`: list, warehouse page with Activate/Deactivate and Edit, new and edit form pages, following decision 23.

**Step 3, verification.** Full regression suite, browser check, and the Phase 1 Done check: warehouses can be created, listed, updated, activated and deactivated per organization; the lookup rejects other organizations' and inactive warehouses; no core change was needed beyond the platform-wide `AuditRecorder`.

How Inventory uses it in Phase 2: `medusa-inventory` depends on `medusa-warehouse-api` only, declares `ModuleDependency("medusa-warehouse")`, stores `warehouse_id` without a database foreign key to Warehouse's table, and calls `requireActive` whenever a command names a warehouse.

## After V1: frontend redesign

Requested on 2026-12-15: the look of the "AeuxGlobal" examples Akansh shared, and lists and forms that work like ServiceNow. Verified on 2026-12-15.

- Look: dark green frame and sidebar, mint page, white cards, Lexend Deca (bundled from `@fontsource-variable/lexend-deca`, nothing loaded from other sites). Colors are CSS variables at the top of `styles.scss`.
- Sidebar: a filter box, one group per module, the account at the bottom. Phones get a menu button.
- Lists (users, sample records, modules): search, sortable columns, a count, paging, and rows that open the record. Search, sorting and page are in the address.
- Users and sample records open on their own pages with breadcrumbs and the actions in the header. Creating one is a form page; the pop-ups for creating are gone.
- Dashboard: number of users, modules turned on, the user's permissions, the user's apps and account.
- Backend additions: `search`, `sort` and `direction` on `GET /api/v1/platform/users` and `GET /api/v1/sample/records`; `GET /api/v1/platform/users/{id}`; `moduleName` in navigation entries.

Checks: `mvnw verify` BUILD SUCCESS (UserAdministrationIT and SampleModuleIT test search, sorting and reading one user); 50 frontend tests and the build pass; checked in the browser at 1366 × 800 and phone width.

For the check, the sample module was turned on in the local dev database and three example records were added.

## Phase 8: Integration verification

Done in one step, on 2026-12-13.

| V1 is complete when | How it was checked |
| --- | --- |
| PostgreSQL starts through Docker Compose | A fresh Compose project with an empty volume |
| Spring Boot and Angular start locally, and migrations succeed | Built from a clean copy without earlier build output. The backend ran on the empty databases |
| Users can log in and permissions are enforced | `AuthenticationIT`, `UserAdministrationIT`, and in the browser |
| Data access is limited to the organization | `SampleModuleIT`, `UserAdministrationIT` |
| Modules are discovered, registered, activated and deactivated safely | `ModuleRegistryIT`, `ModuleAccessIT` |
| Module permissions are registered | `ModuleRegistryIT` |
| Navigation is generated and filtered by permission | `ModuleAccessIT`, frontend tests |
| Settings can be read and changed with validation | `ConfigurationIT`, frontend tests |
| The sample module works without a change to core | `SampleModuleIT`. Core first needed one general addition, `AuthenticatedUser` |
| Relevant tests pass | `mvnw verify`: 67 unit and architecture tests and 46 integration tests. `npm test`: 45 tests |
| Two instances of the same build do not accept each other's tokens | Ran `acme` and `globex` with their own ID, key and database. Each gave 401 for the other's token and showed only its own data. One frontend build served both, with different `config.json` files |
| The README gives reproducible commands | The build, test and Compose commands were run in the clean copy |

Found and fixed in this phase:

- Three pairs of core features depended on each other in circles. `ArchitectureTest` now prevents this.
- Creating a sample record returned no creation time.

## Phase 7: Sample module

| Step | Scope | Status |
| --- | --- | --- |
| 1. Backend | `medusa-modules/medusa-sample`: migration, records API, permissions, navigation entry, settings | Complete |
| 2. Pages | Frontend registration and the pages to list, create and view records | Complete |

### Step 2: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `npm test` and `npm run build` | 45 tests passed; the build passed |
| Browser, against the real backend on a temporary database | Turned the module on and its menu entry appeared; created, listed and viewed records; both settings took effect; turning the module off removed the entry and blocked the typed address; the record page checked at phone width |

The backend and the shell did not change.

### Step 1: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `mvnw verify` | 65 unit and architecture tests and 46 Testcontainers integration tests passed |
| Backend on the Docker database | The module's own V1 migration ran, the module was registered as inactive, and its API answered `MODULE_INACTIVE` |

The only change to core is that `CurrentUser` now implements the new contract `AuthenticatedUser`, which every module needs. The frontend did not change and was not rebuilt.

## Phase 6: Module settings

| Step | Scope | Status |
| --- | --- | --- |
| 1. Backend | Stored values, checks, read and update API, `ConfigurationReader` for modules, required settings before activation, audit | Complete |
| 2. Settings page | Show and change the settings of a module in the browser | Complete |

### Step 2: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `npm test` and `npm run build` | 40 tests passed; the build passed |
| Browser, against the real backend with the test module `test-configurable` on a temporary database | Saved and removed values for the instance and for the organization; a value out of range was not sent; the module could be turned on only after its required setting had a value; phone width checked |

The backend did not change. No installed module has settings yet, so the normal application has no settings page to open.

### Step 1: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `mvnw verify` | 65 unit and architecture tests and 40 Testcontainers integration tests passed |
| Backend on the Docker database | Migration V5 applied; the administrator has both new permissions; a module that is not installed gives 404 |

The frontend did not change and was not rebuilt.

## Phase 5: Angular shell

| Step | Scope | Status |
| --- | --- | --- |
| 1. Login and frame | Angular Material, `/config.json`, login, logout, route guard, token handling, header, dashboard | Complete |
| 2. Menu and modules | Frontend module registry, menu from the backend, blocked pages for modules that are off, module management page | Complete |
| 3. User management | List, create, activate and deactivate users, and assign roles | Complete |

The settings page belongs to Phase 6, and the sample pages to Phase 7.

### Step 3: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `npm test` and `npm run build` | 35 tests passed; the build passed |
| Browser, against the backend on the Docker database | Created a user, deactivated them, and saw the last administrator's role protected |

This left a deactivated user, `demo.user`, in the local database. The backend did not change.

Also fixed: the login page now forwards users who are already logged in.

### Steps 1 and 2: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `npm test` | 28 tests passed. They run the real routes, pages, guards and interceptor against a fake HTTP backend |
| `npm run build` | Passed |
| Browser, against the backend on the Docker database | Wrong password, login, return to the requested page, reload, dashboard, and the module page with no modules |
| Browser, against a fake backend with three modules | Turn on, confirm before turning off, dependency error, module that is not installed, and a phone-sized window |

The backend did not change. No real module exists yet, so a module page has only been opened in the automated tests.

## Phase 4: Module registry

| Step | Scope | Status |
| --- | --- | --- |
| 1. Registry and lifecycle | Discovery, idempotent registration, permission registration, dependency checks, list, activate and deactivate APIs, audit | Complete |
| 2. Enforcement and navigation | `@RequiresActiveModule` checked centrally, and the navigation API for active modules the user may use | Complete |
| 3. Module migrations | `META-INF/medusa/module.properties`, one migration history per module, dependency order, check against the module's declaration | Complete |

### Step 3: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `mvnw verify` | 65 unit and architecture tests and 34 Testcontainers integration tests passed |
| Core and two test-only modules on one database | Each has its own V1 and history table; a restart applies nothing twice |
| Module added later, then removed | Its tables are created, and its data stays |
| Backend on the Docker database | Starts with no new migrations, because no module is installed |

The frontend did not change and was not rebuilt.

### Step 2: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `mvnw verify` | 60 unit and architecture tests and 31 Testcontainers integration tests passed |
| Test-only module with endpoints | Active or inactive, with or without permission: each case gives the expected result |
| Backend on the Docker database | Navigation is empty, because no module is installed, and needs a login |

The frontend did not change and was not rebuilt.

### Step 1: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `mvnw verify` | 59 unit and architecture tests and 27 Testcontainers integration tests passed |
| Test-only modules, added without changing core | Found, registered and managed |
| Backend on the Docker database | Migration V4 applied; the module list is empty, because no module is installed |

The frontend did not change and was not rebuilt.

## Phase 3: Module contracts

Done in one step: the contract types in `medusa-contracts`, the checks on a module's declarations (`ModuleDeclaration` in `medusa-core`), and architecture tests. Nothing discovers or stores modules yet; that is Phase 4.

Verified on 2026-12-13: `mvnw verify` passed, with 54 unit and architecture tests and 23 Testcontainers integration tests. The frontend did not change and was not rebuilt.

## Phase 2: Identity and security

| Step | Scope | Status |
| --- | --- | --- |
| 1. Identity data | Tables, entities and repositories for users, organizations, memberships, roles and permissions; BCrypt; development administrator | Complete |
| 2. Login and tokens | Per-instance RS256 keys, login, logout, `/auth/me`, `/.well-known/jwks.json`, issuer and audience checks, rejection of deactivated users, consistent API errors, correlation ID, login audit events | Complete |
| 3. User administration and permissions | User and role APIs, permission checks on every endpoint, organization scoping, audit of user and role changes, OpenAPI | Complete |

### Step 3: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `mvnw verify` | 17 unit tests and 23 Testcontainers integration tests passed |
| Users and roles endpoints on the Docker database | Passed |
| API documentation in the `dev` profile | Passed |
| API documentation outside `dev` | Not served (404) |

The frontend did not change and was not rebuilt.

### Step 2: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `mvnw verify` | 17 unit tests and 13 Testcontainers integration tests passed |
| Two instances of one build, same key and database | Each rejects the other's tokens |
| Login, `/auth/me` and public key on the Docker database | Passed; no password or token in the logs |
| Start outside `dev` without a signing key | Fails as intended |
| Start outside `dev` with an `openssl` key file | Passed |

The frontend did not change and was not rebuilt.

### Step 1: verified on 2026-12-13

| Check | Result |
| --- | --- |
| `mvnw verify` | 10 unit tests and 4 Testcontainers integration tests passed |
| Backend start on the Docker database from Phase 1 | Passed: migration V2 applied, administrator created |
| Second start | Passed: nothing migrated or created again |

The frontend did not change and was not rebuilt.

## Phase 1, Step 1

Completed:

- Maven reactor with `medusa-contracts`, `medusa-core` and `medusa-application`
- Spring Boot application with a health endpoint, JSON logs and a required instance identity
- Migration orchestrator and the first core migration, `platform_metadata`
- `docker-compose.yml` for PostgreSQL
- Minimal Angular application
- README, architecture decisions, and the source prompts in `docs/prompts`

### Verified on 2026-12-13 (Windows 11, JDK 21.0.13, Node 24.21.0)

| Check | Result |
| --- | --- |
| `mvnw verify` | Build passed; 9 unit tests and 1 Testcontainers integration test passed |
| `docker compose up -d --wait` | Passed: PostgreSQL 18.7 healthy on port 5433 |
| Backend start, empty database | Passed: health UP, 1 core migration applied |
| Backend start, second time | Passed: health UP, 0 migrations applied |
| Default `flyway_schema_history` table absent | Passed |
| Start without `MEDUSA_INSTANCE_ID` | Fails as intended, with no tables created |
| Angular `npm run build` | Passed |
| Angular `npm test` | 1 test passed |
| Angular `npm start`, opened in a browser | Passed, no console errors |

The backend starts used the Docker database. Running against it exposed a time zone error on connect, now fixed (decision 7 in `ARCHITECTURE_DECISIONS.md`).

### Not verified

- The IntelliJ run configuration in `.run/`

## Known limitations

- `platform-administrator` is the only role, and the V1 API has no way to create others. They can only be added in the database for now.
- Anyone allowed to assign roles can assign every role, including to themselves.
- Users cannot change their password, and there is no reset. The V1 API does not include either.
- Repeated failed logins are audited but not slowed down or blocked. The specification does not cover this; decide before the first real deployment.
- Outside the `dev` profile there is no way to create the first user yet. A production bootstrap must be decided before the first real deployment.
