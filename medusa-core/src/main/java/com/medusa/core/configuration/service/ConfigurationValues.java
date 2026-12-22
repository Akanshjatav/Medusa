package com.medusa.core.configuration.service;

import com.medusa.contracts.module.ConfigurationDefinition;
import com.medusa.contracts.module.ConfigurationReader;
import com.medusa.contracts.module.ConfigurationScope;
import com.medusa.core.configuration.entity.ModuleConfiguration;
import com.medusa.core.configuration.repository.ModuleConfigurationRepository;
import com.medusa.core.modules.ModuleDeclaration;
import com.medusa.core.modules.service.InstalledModules;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Works out which value of a setting applies. This is the only place that knows the order:
 * organization, then instance, then default.
 */
@Service
public class ConfigurationValues implements ConfigurationReader {

    private static final Logger log = LoggerFactory.getLogger(ConfigurationValues.class);

    private final InstalledModules installed;
    private final ModuleConfigurationRepository configurations;

    ConfigurationValues(InstalledModules installed, ModuleConfigurationRepository configurations) {
        this.installed = installed;
        this.configurations = configurations;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> find(String key, UUID organizationId) {
        for (ModuleDeclaration module : installed.all()) {
            for (ConfigurationDefinition definition : module.configurations()) {
                if (definition.key().equals(key)) {
                    String moduleId = module.descriptor().id();
                    return Optional.ofNullable(effective(
                            definition, forInstance(moduleId), forOrganization(moduleId, organizationId)));
                }
            }
        }
        throw new IllegalArgumentException("No installed module declares the setting " + key);
    }

    /** Required settings of a module that have neither an instance-wide value nor a default. */
    @Transactional(readOnly = true)
    public List<String> findMissing(ModuleDeclaration module) {
        Map<String, String> values = forInstance(module.descriptor().id());
        return module.configurations().stream()
                .filter(ConfigurationDefinition::required)
                .filter(definition -> effective(definition, values, Map.of()) == null)
                .map(ConfigurationDefinition::key)
                .sorted()
                .toList();
    }

    public Map<String, String> forInstance(String moduleId) {
        return byKey(configurations.findForInstance(moduleId));
    }

    public Map<String, String> forOrganization(String moduleId, UUID organizationId) {
        return organizationId == null
                ? Map.of() : byKey(configurations.findForOrganization(moduleId, organizationId));
    }

    /** The value that applies, or null when there is none. */
    static String effective(
            ConfigurationDefinition definition,
            Map<String, String> instanceValues,
            Map<String, String> organizationValues) {
        if (definition.allowedScopes().contains(ConfigurationScope.ORGANIZATION)
                && isUsable(definition, organizationValues.get(definition.key()))) {
            return organizationValues.get(definition.key());
        }
        if (isUsable(definition, instanceValues.get(definition.key()))) {
            return instanceValues.get(definition.key());
        }
        return definition.defaultValue();
    }

    /** A newer version of a module may no longer accept a value that was stored earlier. */
    private static boolean isUsable(ConfigurationDefinition definition, String value) {
        if (value == null) {
            return false;
        }
        try {
            definition.check(value);
            return true;
        } catch (IllegalArgumentException exception) {
            log.warn("Ignoring the stored value of {}: it is no longer valid", definition.key());
            return false;
        }
    }

    private static Map<String, String> byKey(List<ModuleConfiguration> values) {
        return values.stream().collect(
                Collectors.toMap(ModuleConfiguration::getKey, ModuleConfiguration::getValue));
    }
}
