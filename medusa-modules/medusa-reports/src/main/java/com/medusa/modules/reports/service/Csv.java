package com.medusa.modules.reports.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.StringJoiner;

/**
 * Writes CSV that spreadsheets open as they should: UTF-8 with a byte order mark, quoted where
 * needed, and text that a spreadsheet would run as a formula made harmless.
 */
public final class Csv {

    private final StringBuilder out = new StringBuilder("\uFEFF");

    public Csv row(List<?> values) {
        StringJoiner line = new StringJoiner(",");
        for (Object value : values) {
            line.add(cell(value));
        }
        out.append(line).append("\r\n");
        return this;
    }

    @Override
    public String toString() {
        return out.toString();
    }

    static String cell(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal number) {
            return number.toPlainString();
        }
        if (value instanceof Number || value instanceof Boolean) {
            return value.toString();
        }
        String text = value.toString();
        if (!text.isEmpty() && "=+-@\t\r".indexOf(text.charAt(0)) >= 0) {
            text = "'" + text;
        }
        if (text.contains(",") || text.contains("\"") || text.contains("\n") || text.contains("\r")) {
            text = "\"" + text.replace("\"", "\"\"") + "\"";
        }
        return text;
    }
}
