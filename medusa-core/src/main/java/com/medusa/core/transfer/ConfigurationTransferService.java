package com.medusa.core.transfer;

import com.medusa.contracts.metadata.CustomFieldDefinition;
import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ConfigurationScope;
import com.medusa.contracts.module.ModuleStatus;
import com.medusa.contracts.module.PlatformContract;
import com.medusa.contracts.transfer.TransferableConfiguration;
import com.medusa.contracts.transfer.TransferableConfiguration.Action;
import com.medusa.contracts.transfer.TransferableConfiguration.Planned;
import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.configuration.service.ConfigurationService;
import com.medusa.core.configuration.service.ConfigurationValues;
import com.medusa.core.instance.InstanceProperties;
import com.medusa.core.metadata.repository.CustomFieldStore;
import com.medusa.core.metadata.repository.CustomFieldStore.Status;
import com.medusa.core.metadata.repository.CustomFieldStore.Version;
import com.medusa.core.metadata.service.CustomFieldService;
import com.medusa.core.metadata.service.CustomizableEntityRegistry;
import com.medusa.core.metadata.service.SavedViewService;
import com.medusa.core.metadata.service.SavedViewService.SharedView;
import com.medusa.core.modules.ModuleDeclaration;
import com.medusa.core.modules.service.InstalledModules;
import com.medusa.core.security.CurrentUser;
import com.medusa.core.transfer.ConfigurationPackage.Definition;
import com.medusa.core.transfer.ConfigurationPackage.Field;
import com.medusa.core.transfer.ConfigurationPackage.Section;
import com.medusa.core.transfer.ConfigurationPackage.Setting;
import com.medusa.core.transfer.ConfigurationPackage.Source;
import com.medusa.core.transfer.ConfigurationPackage.View;
import com.medusa.core.transfer.dto.TransferItem;
import com.medusa.core.transfer.dto.TransferPlan;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves configuration between installations (decision 34): module settings, published custom
 * fields and shared saved views. An import is checked as a whole first, and then applies
 * everything or nothing, through the same services, checks and audit as changes made by hand.
 */
@Service
public class ConfigurationTransferService {

    static final int MAX_ITEMS = 1000;
    private static final Pattern RECORD_ID =
            Pattern.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

    private final TransferProperties properties;
    private final InstanceProperties instance;
    private final InstalledModules installed;
    private final ConfigurationValues values;
    private final ConfigurationService configuration;
    private final CustomizableEntityRegistry entities;
    private final CustomFieldStore fieldStore;
    private final CustomFieldService fields;
    private final SavedViewService views;
    private final List<TransferableConfiguration> moduleParts;
    private final ModuleStatus moduleStatus;
    private final JdbcClient jdbc;
    private final AuditService audit;
    private final Clock clock;

    ConfigurationTransferService(TransferProperties properties, InstanceProperties instance,
            InstalledModules installed, ConfigurationValues values, ConfigurationService configuration,
            CustomizableEntityRegistry entities, CustomFieldStore fieldStore, CustomFieldService fields,
            SavedViewService views, ObjectProvider<TransferableConfiguration> moduleParts, ModuleStatus moduleStatus,
            JdbcClient jdbc, AuditService audit, Clock clock) {
        this.properties = properties;
        this.instance = instance;
        this.installed = installed;
        this.values = values;
        this.configuration = configuration;
        this.entities = entities;
        this.fieldStore = fieldStore;
        this.fields = fields;
        this.views = views;
        this.moduleParts = moduleParts.orderedStream().toList();
        this.moduleStatus = moduleStatus;
        this.jdbc = jdbc;
        this.audit = audit;
        this.clock = clock;
    }

    public record Export(String fileName, String content) {
    }

    /** Not read-only: the export itself is audited. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.CONFIGURATION_EXPORT + "')")
    @Transactional
    public Export export(CurrentUser caller) {
        String key = requireKey();
        Map<String, String> modules = new TreeMap<>();
        List<Setting> settings = new ArrayList<>();
        for (ModuleDeclaration module : installed.all()) {
            String moduleId = module.descriptor().id();
            modules.put(moduleId, module.descriptor().version());
            Map<String, String> forInstance = values.forInstance(moduleId);
            Map<String, String> forOrganization = values.forOrganization(moduleId, caller.organizationId());
            for (ConfigurationDefinition definition : module.configurations()) {
                Optional.ofNullable(forInstance.get(definition.key())).ifPresent(value ->
                        settings.add(new Setting(moduleId, ConfigurationScope.PLATFORM, definition.key(), value)));
                if (definition.allowedScopes().contains(ConfigurationScope.ORGANIZATION)) {
                    Optional.ofNullable(forOrganization.get(definition.key())).ifPresent(value -> settings.add(
                            new Setting(moduleId, ConfigurationScope.ORGANIZATION, definition.key(), value)));
                }
            }
        }
        List<Field> customFields = new ArrayList<>();
        entities.all().stream().map(owned -> owned.entity().key()).sorted().forEach(entity ->
                fieldStore.published(entity, false).forEach(version -> customFields.add(new Field(entity,
                        version.definition().key(), Definition.from(version.definition())))));
        List<View> savedViews = views.shared(caller.organizationId()).stream()
                .map(view -> {
                    Cleaned cleaned = withoutRecordIds(view.settings());
                    return new View(view.list(), view.name(), cleaned.settings(), cleaned.omitted());
                })
                .toList();
        List<Section> sections = moduleParts.stream()
                .filter(part -> moduleStatus.isActive(part.moduleId()))
                .sorted(java.util.Comparator.comparing(TransferableConfiguration::kind))
                .map(part -> new Section(part.moduleId(), part.kind(), part.export(caller.organizationId())))
                .filter(section -> !section.items().isEmpty())
                .toList();
        ConfigurationPackage content = new ConfigurationPackage(ConfigurationPackage.FORMAT,
                ConfigurationPackage.FORMAT_VERSION,
                new Source(instance.id(), PlatformContract.VERSION, clock.instant(), modules),
                settings, customFields, savedViews, sections);
        audit.record("platform.configuration.exported", caller.id(), caller.organizationId(), "configuration",
                settings.size() + " settings, " + customFields.size() + " custom fields, " + savedViews.size()
                        + " shared views, " + sections.stream().mapToInt(section -> section.items().size()).sum()
                        + " module items");
        String stamp = content.source().exportedAt().toString().replaceAll("[^0-9T]", "").substring(0, 13);
        return new Export("medusa-configuration-" + instance.id() + "-" + stamp + ".json",
                PackageCodec.write(content, key));
    }

    /** Checks a package and says what importing it would do. Changes nothing. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.CONFIGURATION_IMPORT + "')")
    @Transactional(readOnly = true)
    public TransferPlan preview(CurrentUser caller, String file) {
        return plan(caller, PackageCodec.read(file, requireKey())).result(false);
    }

    /** Applies everything in the package, or nothing when any part of it is blocked. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.CONFIGURATION_IMPORT + "')")
    @Transactional
    public TransferPlan apply(CurrentUser caller, String file) {
        ConfigurationPackage content = PackageCodec.read(file, requireKey());
        // One import at a time, so that the plan still holds when it is applied.
        jdbc.sql("select pg_advisory_xact_lock(hashtext('configuration-import'))").query(Object.class).single();
        Plan plan = plan(caller, content);
        if (!plan.applicable()) {
            return plan.result(false);
        }
        Set<String> authorities = AuthorityUtils.authorityListToSet(
                SecurityContextHolder.getContext().getAuthentication().getAuthorities());
        Set<String> missing = new HashSet<>(plan.needs);
        missing.removeAll(authorities);
        if (!missing.isEmpty()) {
            throw new AccessDeniedException("Importing this package also needs " + String.join(", ",
                    missing.stream().sorted().toList()) + ".");
        }
        plan.settingChanges.forEach((target, changes) ->
                configuration.update(caller, target.module(), target.scope(), changes));
        plan.actions.forEach(Runnable::run);
        long changed = plan.items.stream().filter(item -> !item.action().equals("UNCHANGED")).count();
        audit.record("platform.configuration.imported", caller.id(), caller.organizationId(), "configuration",
                "from " + content.source().instance() + " exported " + content.source().exportedAt() + ": "
                        + changed + " of " + plan.items.size() + " items changed");
        return plan.result(true);
    }

    private record Target(String module, ConfigurationScope scope) {
    }

    private final class Plan {
        final ConfigurationPackage content;
        final List<TransferItem> items = new ArrayList<>();
        final Map<Target, Map<String, String>> settingChanges = new LinkedHashMap<>();
        final List<Runnable> actions = new ArrayList<>();
        final Set<String> needs = new HashSet<>();

        Plan(ConfigurationPackage content) {
            this.content = content;
        }

        void add(String kind, String name, String action, String detail) {
            items.add(new TransferItem(kind, name, action, detail));
        }

        void blocked(String kind, String name, String why) {
            add(kind, name, "BLOCKED", why);
        }

        boolean applicable() {
            return items.stream().noneMatch(item -> item.action().equals("BLOCKED"));
        }

        TransferPlan result(boolean applied) {
            return new TransferPlan(content.source().instance(), content.source().exportedAt(), applicable(),
                    applied, List.copyOf(items));
        }
    }

    private Plan plan(CurrentUser caller, ConfigurationPackage content) {
        Plan plan = new Plan(content);
        int moduleItems = sections(content).stream()
                .mapToInt(section -> section.items() == null ? 0 : section.items().size()).sum();
        if (content.settings().size() + content.customFields().size() + content.savedViews().size()
                + moduleItems > MAX_ITEMS) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_CONTENT, "INVALID_PACKAGE",
                    "A configuration package has at most " + MAX_ITEMS + " items.");
        }
        checkPlatform(plan, content.source());
        Set<String> incompatible = checkModules(plan, content.source());
        planSettings(plan, caller, content.settings(), incompatible);
        planFields(plan, caller, content.customFields(), incompatible);
        planViews(plan, caller, content.savedViews());
        planSections(plan, caller, sections(content), incompatible);
        return plan;
    }

    private static List<Section> sections(ConfigurationPackage content) {
        return content.sections() == null ? List.of() : content.sections();
    }

    /** What modules move themselves, checked by the modules (decision 54). */
    private void planSections(Plan plan, CurrentUser caller, List<Section> sections, Set<String> incompatible) {
        Set<String> seen = new HashSet<>();
        for (Section section : sections) {
            String kind = Objects.requireNonNullElse(section.kind(), "?");
            Optional<TransferableConfiguration> part = moduleParts.stream()
                    .filter(candidate -> candidate.kind().equals(kind)).findFirst();
            if (part.isEmpty() || !Objects.equals(part.get().moduleId(), section.module())) {
                plan.blocked("MODULE_ITEM", kind, "No installed module here takes these items.");
            } else if (!seen.add(kind)) {
                plan.blocked("MODULE_ITEM", kind, "The package has these items twice.");
            } else if (incompatible.contains(section.module())) {
                plan.blocked("MODULE_ITEM", kind, "The module's version here is not compatible.");
            } else if (!moduleStatus.isActive(section.module())) {
                plan.blocked("MODULE_ITEM", kind, "Switch on the module " + section.module() + " first.");
            } else if (section.items() == null || section.items().stream().anyMatch(Objects::isNull)) {
                plan.blocked("MODULE_ITEM", kind, "The package has an empty item.");
            } else {
                for (Planned planned : part.get().plan(caller, section.items())) {
                    plan.add(kind, planned.name(), planned.action().name(), planned.detail());
                    if (planned.action() == Action.CREATE || planned.action() == Action.UPDATE) {
                        plan.needs.add(part.get().permission());
                        plan.actions.add(planned.apply());
                    }
                }
            }
        }
    }

    /** A package from a newer platform, or another major version, may hold what this one cannot check. */
    private static void checkPlatform(Plan plan, Source source) {
        String[] theirs = Objects.requireNonNullElse(source.platformContract(), "").split("\\.");
        String[] ours = PlatformContract.VERSION.split("\\.");
        boolean fits = theirs.length == 2 && theirs[0].equals(ours[0])
                && theirs[1].matches("\\d{1,4}") && Integer.parseInt(theirs[1]) <= Integer.parseInt(ours[1]);
        if (!fits) {
            plan.blocked("PACKAGE", "Platform version", "The package comes from platform version "
                    + source.platformContract() + "; this installation runs " + PlatformContract.VERSION
                    + " and imports packages from " + ours[0] + ".0 up to it.");
        }
    }

    /** @return modules whose items cannot be imported, because their major versions differ */
    private Set<String> checkModules(Plan plan, Source source) {
        Set<String> incompatible = new HashSet<>();
        Map<String, String> theirs = Objects.requireNonNullElse(source.modules(), Map.of());
        for (ModuleDeclaration module : installed.all()) {
            String id = module.descriptor().id();
            String version = theirs.get(id);
            if (version != null && !major(version).equals(major(module.descriptor().version()))) {
                incompatible.add(id);
                plan.blocked("PACKAGE", module.descriptor().name(), "Version " + version + " in the package,"
                        + " version " + module.descriptor().version() + " here. Settings and fields of a module"
                        + " move only between versions with the same first number.");
            }
        }
        return incompatible;
    }

    private void planSettings(Plan plan, CurrentUser caller, List<Setting> settings, Set<String> incompatible) {
        Set<String> seen = new HashSet<>();
        for (Setting setting : settings) {
            String name = setting.module() + " · " + setting.key()
                    + (setting.scope() == ConfigurationScope.ORGANIZATION ? " (your organization)" : "");
            Optional<ModuleDeclaration> module = Optional.ofNullable(setting.module()).flatMap(installed::find);
            Optional<ConfigurationDefinition> definition = module.flatMap(found -> found.configurations().stream()
                    .filter(candidate -> candidate.key().equals(setting.key())).findFirst());
            if (module.isEmpty()) {
                plan.blocked("SETTING", name, "This module is not installed here.");
            } else if (incompatible.contains(setting.module())) {
                plan.blocked("SETTING", name, "The module's version here is not compatible.");
            } else if (definition.isEmpty()) {
                plan.blocked("SETTING", name, "This module has no such setting here.");
            } else if (setting.scope() == null || !definition.get().allowedScopes().contains(setting.scope())) {
                plan.blocked("SETTING", name, "This setting cannot be set for "
                        + (setting.scope() == ConfigurationScope.ORGANIZATION ? "an organization." : "this scope."));
            } else if (!seen.add(setting.module() + "|" + setting.scope() + "|" + setting.key())) {
                plan.blocked("SETTING", name, "The package has this setting twice.");
            } else {
                Optional<String> problem = problem(definition.get(), setting.value());
                if (problem.isPresent()) {
                    plan.blocked("SETTING", name, problem.get());
                    continue;
                }
                String current = (setting.scope() == ConfigurationScope.PLATFORM
                        ? values.forInstance(setting.module())
                        : values.forOrganization(setting.module(), caller.organizationId())).get(setting.key());
                if (setting.value().equals(current)) {
                    plan.add("SETTING", name, "UNCHANGED", null);
                    continue;
                }
                plan.add("SETTING", name, current == null ? "CREATE" : "UPDATE",
                        (current == null ? "" : "From " + current + " to ") + setting.value());
                plan.needs.add(PlatformPermissions.CONFIGURATION_UPDATE);
                plan.settingChanges.computeIfAbsent(new Target(setting.module(), setting.scope()),
                        target -> new TreeMap<>()).put(setting.key(), setting.value());
            }
        }
    }

    private static Optional<String> problem(ConfigurationDefinition definition, String value) {
        if (value == null || value.length() > 4000 || value.indexOf('\0') >= 0) {
            return Optional.of("The value must be text of at most 4000 characters.");
        }
        try {
            definition.check(value);
            return Optional.empty();
        } catch (IllegalArgumentException exception) {
            return Optional.of(exception.getMessage() + ".");
        }
    }

    private void planFields(Plan plan, CurrentUser caller, List<Field> fieldsToImport, Set<String> incompatible) {
        Set<String> seen = new HashSet<>();
        Map<String, Integer> added = new TreeMap<>();
        for (Field field : fieldsToImport) {
            String name = field.entity() + " · " + field.key();
            Optional<CustomizableEntityRegistry.Owned> owned =
                    Optional.ofNullable(field.entity()).flatMap(entities::find);
            if (owned.isEmpty()) {
                plan.blocked("CUSTOM_FIELD", name, "No installed module lets this kind of record have custom fields.");
                continue;
            }
            name = owned.get().entity().label() + " · " + field.key();
            if (incompatible.contains(owned.get().owner().moduleId())) {
                plan.blocked("CUSTOM_FIELD", name, "The module's version here is not compatible.");
                continue;
            }
            if (!seen.add(field.entity() + "|" + field.key())) {
                plan.blocked("CUSTOM_FIELD", name, "The package has this field twice.");
                continue;
            }
            CustomFieldDefinition definition;
            try {
                definition = Objects.requireNonNull(field.definition(), "The field has no definition")
                        .toDefinition(field.key());
            } catch (IllegalArgumentException | NullPointerException exception) {
                plan.blocked("CUSTOM_FIELD", name, exception.getMessage() + ".");
                continue;
            }
            name = owned.get().entity().label() + " · " + definition.label();
            if (owned.get().entity().systemFields().stream().anyMatch(system -> system.equalsIgnoreCase(field.key()))) {
                plan.blocked("CUSTOM_FIELD", name, field.key() + " is controlled by the system.");
                continue;
            }
            Optional<CustomFieldStore.Field> existing = fieldStore.fields(field.entity()).stream()
                    .filter(candidate -> candidate.key().equals(field.key())).findFirst();
            if (existing.isEmpty()) {
                int count = added.merge(field.entity(), 1, Integer::sum);
                if (fieldStore.fields(field.entity()).size() + count > 100) {
                    plan.blocked("CUSTOM_FIELD", name, "This kind of record would have more than 100 fields.");
                    continue;
                }
                plan.add("CUSTOM_FIELD", name, "CREATE", "Published as version 1");
                plan.needs.add(PlatformPermissions.METADATA_MANAGE);
                plan.actions.add(() -> fields.publishImported(caller, field.entity(), definition));
                continue;
            }
            List<Version> versions = fieldStore.versions(existing.get().id());
            Optional<Version> published = versions.stream().filter(v -> v.status() == Status.PUBLISHED).findFirst();
            if (versions.stream().anyMatch(v -> v.status() == Status.DRAFT)) {
                plan.blocked("CUSTOM_FIELD", name, "It has an unpublished draft here. Publish or discard it first.");
            } else if (published.isPresent() && published.get().definition().equals(definition)) {
                plan.add("CUSTOM_FIELD", name, "UNCHANGED", null);
            } else {
                long rejected = owned.get().owner().countRejected(field.entity(), field.key(), definition::accepts);
                if (rejected > 0) {
                    plan.blocked("CUSTOM_FIELD", name, rejected + (rejected == 1 ? " record here has" : " records"
                            + " here have") + " a value this version does not allow.");
                    continue;
                }
                int next = versions.stream().mapToInt(Version::version).max().orElse(0) + 1;
                plan.add("CUSTOM_FIELD", name, "UPDATE", (published.isEmpty() ? "Brings back the retired field as"
                        : "Published as") + " version " + next);
                plan.needs.add(PlatformPermissions.METADATA_MANAGE);
                plan.actions.add(() -> fields.publishImported(caller, field.entity(), definition));
            }
        }
    }

    private void planViews(Plan plan, CurrentUser caller, List<View> viewsToImport) {
        Map<String, SharedView> existing = new TreeMap<>();
        List<SharedView> shared = views.shared(caller.organizationId());
        shared.forEach(view -> existing.put(viewKey(view.list(), view.name()), view));
        Set<String> seen = new HashSet<>();
        Map<String, Integer> added = new TreeMap<>();
        for (View view : viewsToImport) {
            String name = view.list() + " · " + view.name();
            Cleaned cleaned = withoutRecordIds(Objects.requireNonNullElse(view.settings(), Map.of()));
            try {
                SavedViewService.check(view.list(), view.name(), cleaned.settings());
            } catch (ApiException exception) {
                plan.blocked("SAVED_VIEW", name, exception.getMessage());
                continue;
            }
            String key = viewKey(view.list(), view.name());
            if (!seen.add(key)) {
                plan.blocked("SAVED_VIEW", name, "The package has this view twice.");
                continue;
            }
            Set<String> omitted = new java.util.TreeSet<>(cleaned.omitted());
            omitted.addAll(Objects.requireNonNullElse(view.omitted(), List.<String>of()));
            String note = omitted.isEmpty() ? "" : " Left out, because it pointed at records in the other"
                    + " installation: " + String.join(", ", omitted) + ".";
            SharedView current = existing.get(key);
            String strippedName = view.name().strip();
            if (current == null) {
                int count = added.merge(view.list(), 1, Integer::sum);
                if (shared.stream().filter(other -> other.list().equals(view.list())).count() + count > 100) {
                    plan.blocked("SAVED_VIEW", name, "This list would have more than 100 shared views.");
                    continue;
                }
                plan.add("SAVED_VIEW", name, "CREATE", ("Shared with your organization." + note).strip());
                plan.needs.add(PlatformPermissions.VIEW_SHARE);
                plan.actions.add(() -> views.create(caller, true, view.list(), strippedName, true,
                        cleaned.settings()));
            } else if (PackageCodec.canonical(current.settings()).equals(PackageCodec.canonical(cleaned.settings()))) {
                plan.add("SAVED_VIEW", name, "UNCHANGED", note.isEmpty() ? null : note.strip());
            } else {
                plan.add("SAVED_VIEW", name, "UPDATE", ("Its filters, sorting or columns change." + note).strip());
                plan.needs.add(PlatformPermissions.VIEW_SHARE);
                plan.actions.add(() -> views.update(caller, true, current.id(), current.name(), true,
                        cleaned.settings()));
            }
        }
    }

    private static String viewKey(String list, String name) {
        return list + "|" + (name == null ? "" : name.strip().toLowerCase(Locale.ROOT));
    }

    private record Cleaned(Map<String, Object> settings, List<String> omitted) {
    }

    /** Record IDs differ between installations, so settings that hold one are left out. */
    private static Cleaned withoutRecordIds(Map<String, Object> settings) {
        Map<String, Object> kept = new LinkedHashMap<>();
        List<String> omitted = new ArrayList<>();
        for (Map.Entry<String, Object> entry : settings.entrySet()) {
            Object value = entry.getValue();
            if (value instanceof String text && RECORD_ID.matcher(text).matches()) {
                omitted.add(entry.getKey());
            } else if (value instanceof List<?> items && items.stream()
                    .anyMatch(item -> item instanceof String text && RECORD_ID.matcher(text).matches())) {
                omitted.add(entry.getKey());
                kept.put(entry.getKey(), items.stream()
                        .filter(item -> !(item instanceof String text && RECORD_ID.matcher(text).matches())).toList());
            } else {
                kept.put(entry.getKey(), value);
            }
        }
        return new Cleaned(kept, omitted);
    }

    private static String major(String version) {
        return version.split("\\.")[0];
    }

    private String requireKey() {
        if (!properties.enabled()) {
            throw new ApiException(HttpStatus.CONFLICT, "TRANSFER_KEY_MISSING", "Moving configuration is off here:"
                    + " set MEDUSA_TRANSFER_KEY, at least " + TransferProperties.MIN_KEY_LENGTH + " characters and"
                    + " the same in every installation that exchanges configuration.");
        }
        return properties.key();
    }
}
