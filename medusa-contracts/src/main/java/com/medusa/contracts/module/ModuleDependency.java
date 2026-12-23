package com.medusa.contracts.module;

import java.util.regex.Pattern;

/**
 * Another module this one cannot work without.
 *
 * @param moduleId identifier of the other module
 * @param minimumVersion the oldest version of the other module that this one works with, such as
 *     {@code 1.2.0}, or {@code null} for any version. A later version fits only while its major
 *     number is the same, so {@code 1.2.0} accepts 1.2.0 and 1.9.3 but not 1.1.0 or 2.0.0. The
 *     application does not start when an installed module does not fit. Since contract 1.6.
 */
public record ModuleDependency(String moduleId, String minimumVersion) {

    private static final Pattern VERSION = Pattern.compile("\\d+\\.\\d+\\.\\d+(-[0-9A-Za-z.-]+)?");

    public ModuleDependency {
        Definitions.requireModuleId(moduleId, "dependency module id");
        if (minimumVersion != null) {
            Definitions.requireMatch(
                    minimumVersion, "minimum version", VERSION, 50, "a version such as 1.2.0");
        }
    }

    /** A dependency on any version of the other module. */
    public ModuleDependency(String moduleId) {
        this(moduleId, null);
    }
}
