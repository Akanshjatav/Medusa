package com.medusa.modules.inventory.api;

import java.time.LocalDate;
import java.util.UUID;

/**
 * A posted issue of reserved stock.
 *
 * @param documentId the stock document, as Inventory shows it
 * @param postingDate the organization's date of the posting
 */
public record IssuedStock(UUID documentId, LocalDate postingDate) {
}
