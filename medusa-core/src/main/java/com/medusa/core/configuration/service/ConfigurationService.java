package com.medusa.core.configuration.service;

import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ConfigurationScope;
import com.medusa.core.audit.service.AuditService;
import com.medusa.core.authorization.PlatformPermissions;
import com.medusa.core.common.exception.ApiException;
import com.medusa.core.configuration.dto.ConfigurationResponse;
import com.medusa.core.configuration.dto.SettingResponse;
import com.medusa.core.configuration.dto.UpdateConfigurationRequest;
import com.medusa.core.configuration.entity.ModuleConfiguration;
import com.medusa.core.configuration.repository.ModuleConfigurationRepository;
import com.medusa.core.modules.ModuleDeclaration;
import com.medusa.core.modules.entity.RegisteredModule;
import com.medusa.core.modules.repository.RegisteredModuleRepository;
import com.medusa.core.modules.service.InstalledModules;
import com.medusa.core.organizations.entity.Organization;
import com.medusa.core.organizations.repository.OrganizationRepository;
import com.medusa.core.security.CurrentUser;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Shows and changes the settings of installed modules, active or not. Organization values are
 * always those of the caller's own organization.
 */
@Service
public class ConfigurationService {

    /** Size of the value column. */
    private static final int MAX_LENGTH = 4000;

    private final InstalledModules installed;
    private final ConfigurationValues values;
    private final ModuleConfigurationRepository configurations;
    private final RegisteredModuleRepository modules;
    private final OrganizationRepository organizations;
    private final AuditService audit;

    ConfigurationService(
            InstalledModules installed,
            ConfigurationValues values,
            ModuleConfigurationRepository configurations,
            RegisteredModuleRepository modules,
            OrganizationRepository organizations,
            AuditService audit) {
        this.installed = installed;
        this.values = values;
        this.configurations = configurations;
        this.modules = modules;
        this.organizations = organizations;
        this.audit = audit;
    }

    @PreAuthorize("hasAuthority('" + PlatformPermissions.CONFIGURATION_READ + "')")
    @Transactional(readOnly = true)
    public ConfigurationResponse get(CurrentUser caller, String moduleId) {
        return describe(caller, findDeclaration(moduleId));
    }

    /** Changes the given settings and leaves the others alone. Either all changes apply or none. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.CONFIGURATION_UPDATE + "')")
    @Transactional
    public ConfigurationResponse update(
            CurrentUser caller, String moduleId, UpdateConfigurationRequest request) {
        return update(caller, moduleId, request.scope(), request.values());
    }

    /** As {@link #update(CurrentUser, String, UpdateConfigurationRequest)}, for configuration imports. */
    @PreAuthorize("hasAuthority('" + PlatformPermissions.CONFIGURATION_UPDATE + "')")
    @Transactional
    public ConfigurationResponse update(
            CurrentUser caller, String moduleId, ConfigurationScope scope, Map<String, String> newValues) {
        ModuleDeclaration declaration = findDeclaration(moduleId);
        // Activation depends on required settings, so it must not happen at the same time.
        RegisteredModule module = modules.lockAll().stream()
                .filter(candidate -> candidate.getModuleId().equals(moduleId))
                .findFirst()
                .orElseThrow();
        Map<String, ConfigurationDefinition> definitions = declaration.configurations().stream()
                .collect(Collectors.toMap(ConfigurationDefinition::key, Function.identity()));
        // Ordered, so that errors and audit details do not depend on the order in the request.
        Map<String, String> changes = new TreeMap<>(newValues);
        changes.forEach((key, value) -> check(definitions.get(key), key, value, scope));

        boolean forInstance = scope == ConfigurationScope.PLATFORM;
        Organization organization =
                forInstance ? null : organizations.getReferenceById(caller.organizationId());
        Map<String, ModuleConfiguration> stored = (forInstance
                        ? configurations.findForInstance(moduleId)
                        : configurations.findForOrganization(moduleId, caller.organizationId())).stream()
                .collect(Collectors.toMap(ModuleConfiguration::getKey, Function.identity()));

        TreeSet<String> changed = new TreeSet<>();
        changes.forEach((key, value) -> {
            ModuleConfiguration current = stored.get(key);
            if (current == null && value != null) {
                configurations.save(new ModuleConfiguration(module, organization, key, value));
                changed.add(key);
            } else if (current != null && value == null) {
                configurations.delete(current);
                changed.add(key);
            } else if (current != null && !current.getValue().equals(value)) {
                current.change(value);
                changed.add(key);
            }
        });
        if (!changed.isEmpty()) {
            configurations.flush();
            // Only the keys: a setting may hold something that does not belong in the audit log.
            audit.record("configuration.changed", caller.id(), caller.organizationId(),
                    "module:" + moduleId, scope + " " + changed);
        }
        return describe(caller, declaration);
    }

    private ModuleDeclaration findDeclaration(String moduleId) {
        return installed.find(moduleId).orElseThrow(() -> new ApiException(
                HttpStatus.NOT_FOUND, "MODULE_NOT_FOUND", "There is no such module in the running application."));
    }

    private static void check(
            ConfigurationDefinition definition, String key, String value, ConfigurationScope scope) {
        if (definition == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UNKNOWN_CONFIGURATION",
                    "This module has no setting " + key + ".");
        }
        if (!definition.allowedScopes().contains(scope)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CONFIGURATION_SCOPE_NOT_ALLOWED",
                    key + " can only be set for the whole instance.");
        }
        if (value == null) {
            if (scope == ConfigurationScope.PLATFORM
                    && definition.required() && definition.defaultValue() == null) {
                throw invalid(key + " must have a value");
            }
            return;
        }
        if (value.length() > MAX_LENGTH || value.indexOf('\0') >= 0) {
            throw invalid(key + " must have at most " + MAX_LENGTH + " characters and no null characters");
        }
        try {
            definition.check(value);
        } catch (IllegalArgumentException exception) {
            throw invalid(exception.getMessage());
        }
    }

    private static ApiException invalid(String problem) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CONFIGURATION", problem + ".");
    }

    private ConfigurationResponse describe(CurrentUser caller, ModuleDeclaration declaration) {
        String moduleId = declaration.descriptor().id();
        Map<String, String> instanceValues = values.forInstance(moduleId);
        Map<String, String> organizationValues = values.forOrganization(moduleId, caller.organizationId());
        List<SettingResponse> settings = declaration.configurations().stream()
                .map(definition -> SettingResponse.from(
                        definition,
                        instanceValues.get(definition.key()),
                        organizationValues.get(definition.key()),
                        ConfigurationValues.effective(definition, instanceValues, organizationValues)))
                .toList();
        return new ConfigurationResponse(moduleId, declaration.descriptor().name(), settings);
    }
}
