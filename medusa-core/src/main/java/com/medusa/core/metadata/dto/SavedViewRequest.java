package com.medusa.core.metadata.dto;

import jakarta.validation.constraints.NotNull;
import java.util.Map;

/**
 * A saved view, as it is created or replaced.
 *
 * @param shared whether everyone in the organization sees it; needs {@code platform.view.share}
 * @param settings the list's filters, sorting and columns: at most 20 entries, each text (up to
 *     200 characters), a number, yes/no, or a list of up to 50 texts (up to 100 characters each)
 */
public record SavedViewRequest(@NotNull String name, boolean shared, @NotNull Map<String, Object> settings) {
}
