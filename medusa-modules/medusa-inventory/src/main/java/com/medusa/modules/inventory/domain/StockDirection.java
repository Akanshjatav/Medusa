package com.medusa.modules.inventory.domain;

/** Whether a line adds stock or removes it. Stored as 1 or -1. */
public enum StockDirection {

    IN(1),
    OUT(-1);

    private final int sign;

    StockDirection(int sign) {
        this.sign = sign;
    }

    public int sign() {
        return sign;
    }

    public StockDirection opposite() {
        return this == IN ? OUT : IN;
    }

    public static StockDirection ofSign(int sign) {
        return sign > 0 ? IN : OUT;
    }
}
