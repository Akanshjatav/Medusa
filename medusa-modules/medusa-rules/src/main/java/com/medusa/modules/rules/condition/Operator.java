package com.medusa.modules.rules.condition;

/** Comparisons a condition may make. Which ones fit depends on the fact's type. */
public enum Operator {
    EQ,
    NE,
    GT,
    GE,
    LT,
    LE,
    /** The fact is one of a list of values. */
    IN
}
