package com.medusa.modules.quality.domain;

/** What closing a recall does with the stock it blocked. */
public enum RecallResolution {
    /** Back into available stock. */
    RELEASE,
    /** Out of stock for good, through a stock issue per warehouse. */
    SCRAP
}
