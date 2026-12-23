package com.medusa.modules.workflow.flow;

import java.util.List;

/** A flow's steps do not fit the kind of record, the people or the rules of flows. */
public class InvalidFlowException extends RuntimeException {

    private final List<String> problems;

    public InvalidFlowException(List<String> problems) {
        super(String.join(" ", problems));
        this.problems = List.copyOf(problems);
    }

    public List<String> problems() {
        return problems;
    }
}
