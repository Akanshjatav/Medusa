package com.medusa.modules.sales.api;

import com.medusa.contracts.security.AuthenticatedUser;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * A customer return was posted: its goods were received back into stock (decision 45). Sales
 * publishes it inside the posting transaction, once per return, after the stock was received.
 * Listeners run in that transaction, so a listener that fails makes the posting fail. It is also
 * recorded in the outbox as {@link #OUTBOX_TYPE}, for receivers that may run afterwards. The Quality
 * module listens, to hold the goods for inspection.
 *
 * @param caller who posted the return
 * @param number the return's number, such as RET-00001
 * @param orderNumber the sales order's number
 * @param stockDocumentId the receipt in Inventory
 * @param lines in each product's base unit
 */
public record ReturnPosted(AuthenticatedUser caller, UUID returnId, String number, String orderNumber,
        UUID warehouseId, UUID stockDocumentId, List<Line> lines) {

    public ReturnPosted {
        lines = List.copyOf(lines);
    }

    /** The event type in the outbox (decision 58), for receivers that may run after the posting. */
    public static final String OUTBOX_TYPE = "sales.return.posted";

    /** What the outbox keeps of the event: everything but the caller, who is kept by ID. */
    public Recorded recorded() {
        return new Recorded(returnId, number, orderNumber, warehouseId, stockDocumentId, caller.id(), lines);
    }

    /** The payload of {@link #OUTBOX_TYPE}. */
    public record Recorded(UUID returnId, String number, String orderNumber, UUID warehouseId,
            UUID stockDocumentId, UUID postedBy, List<Line> lines) {
    }

    /** @param lineId the return line, unique for good */
    public record Line(UUID lineId, UUID productId, UUID baseUnitId, BigDecimal quantity) {
    }
}
