package com.medusa.modules.inventory.domain;

/**
 * A document is a draft until it is posted or cancelled. Only a draft can change; posted and
 * cancelled are final. Posting writes the movements and balances; cancelling writes nothing.
 */
public enum StockDocumentStatus {
    DRAFT,
    POSTED,
    CANCELLED
}
