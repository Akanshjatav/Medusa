package com.medusa.modules.procurement.service;

import java.util.Locale;

final class Texts {

    private Texts() {
    }

    /** Null for null or blank, otherwise without surrounding spaces. */
    static String optional(String text) {
        return text == null || text.isBlank() ? null : text.strip();
    }

    static String code(String code) {
        return code.strip().toUpperCase(Locale.ROOT);
    }

    /** A LIKE pattern for a search, lower case, with {@code \}, {@code %} and {@code _} escaped. */
    static String containing(String search) {
        String escaped = search.strip().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
        return "%" + escaped + "%";
    }
}
