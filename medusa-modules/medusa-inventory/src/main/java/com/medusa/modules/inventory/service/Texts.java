package com.medusa.modules.inventory.service;

import java.util.Locale;

/** Text clean-up shared by the services of this module. */
final class Texts {

    private Texts() {
    }

    static String code(String code) {
        return code.strip().toUpperCase(Locale.ROOT);
    }

    /** @return null for a missing or blank description */
    static String optional(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    /** A LIKE pattern for lower-cased values containing {@code search}. */
    static String containing(String search) {
        String escaped = search.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
