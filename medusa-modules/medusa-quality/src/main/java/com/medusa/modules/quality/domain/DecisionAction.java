package com.medusa.modules.quality.domain;

/** What a decision does with the goods. */
public enum DecisionAction {
    /** Back into available stock. */
    RELEASE,
    /** From waiting to blocked. */
    BLOCK,
    /** Out of stock for good, through a stock issue. */
    SCRAP
}
