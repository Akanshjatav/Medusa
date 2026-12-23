package com.medusa.modules.procurement.api;

import com.medusa.contracts.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A goods receipt was posted: its goods were received into stock (decision 46). Procurement
 * publishes it inside the posting transaction, once per receipt, after the stock was received.
 * Listeners run in that transaction, so a listener that fails makes the posting fail. The Quality
 * module listens, to hold goods of products that must be inspected on receipt.
 *
 * @param caller who posted the receipt
 * @param number the receipt's number, such as GR-00001
 * @param orderNumber the purchase order's number
 * @param stockDocumentId the receipt in Inventory
 */
public record GoodsReceiptPosted(AuthenticatedUser caller, UUID receiptId, String number, String orderNumber,
        UUID warehouseId, UUID stockDocumentId, List<Line> lines) {

    public GoodsReceiptPosted {
        lines = List.copyOf(lines);
    }

    /**
     * @param lineId the receipt line, unique for good
     * @param quantity in {@code unitId}, one of the product's units
     */
    public record Line(UUID lineId, UUID productId, UUID unitId, BigDecimal quantity) {
    }
}
