package com.medusa.contracts.module;

import java.util.regex.Pattern;

/**
 * Identity of a module.
 *
 * @param id permanent identifier, such as {@code medusa-sample}; never change it after release
 * @param name display name
 * @param description one or two sentences for administrators
 * @param version version of the module, such as {@code 1.2.0}
 * @param contractVersion always {@link PlatformContract#VERSION}
 */
public record ModuleDescriptor(
        String id, String name, String description, String version, String contractVersion) {

    private static final Pattern VERSION = Pattern.compile("\\d+\\.\\d+\\.\\d+(-[0-9A-Za-z.-]+)?");
    private static final Pattern CONTRACT_VERSION = Pattern.compile("\\d+\\.\\d+");

    public ModuleDescriptor {
        Definitions.requireModuleId(id, "module id");
        Definitions.requireText(name, "module name", 100);
        Definitions.requireText(description, "module description", 500);
        Definitions.requireMatch(version, "module version", VERSION, 50, "a version such as 1.2.0");
        Definitions.requireMatch(
                contractVersion, "contract version", CONTRACT_VERSION, 20, "a version such as 1.0");
    }
}
