package com.medusa.core.modules.dto;

import java.util.List;

/**
 * One module with what it needs, what needs it and what it lets roles do.
 *
 * @param contractVersion the platform contract it was built against, or {@code null} when it is
 *     not installed
 * @param needs the modules it needs, in the order it declares them
 * @param neededBy the modules that need it, by identifier
 * @param permissions what roles can be allowed to do in it; empty when it is not installed
 */
public record ModuleDetailResponse(
        ModuleResponse module,
        String contractVersion,
        List<Need> needs,
        List<Dependent> neededBy,
        List<Permission> permissions) {

    /**
     * @param minimumVersion the oldest version it works with, or {@code null} for any
     * @param version the version that is installed or was last installed, or {@code null} when
     *     the platform has never seen the module
     * @param fits whether the module is installed in a version that fits
     */
    public record Need(
            String moduleId,
            String name,
            String minimumVersion,
            String version,
            boolean installed,
            boolean active,
            boolean fits) {
    }

    public record Dependent(String moduleId, String name, boolean active) {
    }

    public record Permission(String key, String description) {
    }
}
