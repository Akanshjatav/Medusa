package com.medusa.core.configuration.dto;

import java.util.List;

/** The settings of one module, in the order in which the module declares them. */
public record ConfigurationResponse(String moduleId, String moduleName, List<SettingResponse> settings) {
}
