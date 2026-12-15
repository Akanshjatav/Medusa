package com.medusa.contracts.module;

import java.math.BigDecimal;

/** Type of a configuration value. Values are exchanged and stored as text. */
public enum ConfigurationType {
    STRING {
        @Override
        public Object parse(String value) {
            return value;
        }
    },
    INTEGER {
        @Override
        public Object parse(String value) {
            return Long.valueOf(value);
        }
    },
    DECIMAL {
        @Override
        public Object parse(String value) {
            return new BigDecimal(value);
        }
    },
    BOOLEAN {
        @Override
        public Object parse(String value) {
            return switch (value) {
                case "true" -> true;
                case "false" -> false;
                default -> throw new IllegalArgumentException("not true or false");
            };
        }
    };

    /**
     * Converts text to a {@link String}, {@link Long}, {@link BigDecimal} or {@link Boolean}.
     *
     * @throws IllegalArgumentException if the text is not valid for this type
     */
    public abstract Object parse(String value);
}
