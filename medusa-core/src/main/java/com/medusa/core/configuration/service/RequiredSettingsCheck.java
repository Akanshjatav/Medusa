package com.medusa.core.configuration.service;

import com.medusa.core.modules.ActivationCheck;
import com.medusa.core.modules.ModuleDeclaration;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Keeps a module inactive until its required settings have values. */
@Component
class RequiredSettingsCheck implements ActivationCheck {

    private final ConfigurationValues values;

    RequiredSettingsCheck(ConfigurationValues values) {
        this.values = values;
    }

    @Override
    public Optional<Problem> check(ModuleDeclaration module) {
        List<String> missing = values.findMissing(module);
        return missing.isEmpty()
                ? Optional.empty()
                : Optional.of(new Problem("MODULE_CONFIGURATION_MISSING",
                        "This module needs values for these settings: " + String.join(", ", missing) + "."));
    }
}
