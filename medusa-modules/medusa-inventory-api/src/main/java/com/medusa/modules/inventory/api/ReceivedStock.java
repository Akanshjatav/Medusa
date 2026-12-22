package com.medusa.modules.inventory.api;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A posted stock receipt.
 *
 * @param documentId the stock document, as Inventory shows it
 * @param postingDate the organization's date of the posting
 */
public record ReceivedStock(UUID documentId, LocalDate postingDate) {
}
