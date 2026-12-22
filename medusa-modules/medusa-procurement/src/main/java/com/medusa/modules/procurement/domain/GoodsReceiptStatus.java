package com.medusa.modules.procurement.domain;

/** Where a goods receipt stands. Only a draft can be changed; posting is final. */
public enum GoodsReceiptStatus {
    DRAFT,
    /** The stock was received. Final. */
    POSTED,
    /** Final; nothing was received. */
    CANCELLED
}
