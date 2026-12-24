package com.medusa.modules.procurement.api;

import com.medusa.contracts.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A goods receipt was posted: its goods were received into stock (decision 46). Procurement
 * publishes it inside the posting transaction, once per receipt, after the stock was received.
 * Listeners run in that transaction, so a listener that fails makes the posting fail. It is also
 * recorded in the outbox as {@link #OUTBOX_TYPE}, for receivers that may run afterwards. The Quality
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

    /** The event type in the outbox (decision 58), for receivers that may run after the posting. */
    public static final String OUTBOX_TYPE = "procurement.goods-receipt.posted";

    /** What the outbox keeps of the event: everything but the caller, who is kept by ID. */
    public Recorded recorded() {
        return new Recorded(receiptId, number, orderNumber, warehouseId, stockDocumentId, caller.id(), lines);
    }

    /** The payload of {@link #OUTBOX_TYPE}. */
    public record Recorded(UUID receiptId, String number, String orderNumber, UUID warehouseId,
            UUID stockDocumentId, UUID postedBy, List<Line> lines) {
    }

    /**
     * @param lineId the receipt line, unique for good
     * @param quantity in {@code unitId}, one of the product's units
     */
    public record Line(UUID lineId, UUID productId, UUID unitId, BigDecimal quantity) {
    }
}
