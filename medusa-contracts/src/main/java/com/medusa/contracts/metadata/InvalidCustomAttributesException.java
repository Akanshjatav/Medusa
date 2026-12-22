package com.medusa.contracts.metadata;

import java.util.List;

/** Custom values that cannot be saved. The problems can be shown to people. */
public class InvalidCustomAttributesException extends IllegalArgumentException {

    private final List<String> problems;

    public InvalidCustomAttributesException(List<String> problems) {
        super(String.join(" ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
