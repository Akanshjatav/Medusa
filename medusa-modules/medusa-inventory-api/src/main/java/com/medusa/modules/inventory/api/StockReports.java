package com.medusa.modules.inventory.api;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Reads the stock ledger for reports (decision 60). The caller checks its own permissions first.
 * Every list is cut at {@code limit} rows; ask for one more than you show to know whether it was cut.
 */
public interface StockReports {

    /**
     * Stock of each product in each warehouse, summed over locations, by product code and then
     * warehouse. Rows with nothing on hand are left out. A null warehouse or product means all.
     */
    List<StockPosition> stock(UUID organizationId, UUID warehouseId, UUID productId, int limit);

    /**
     * Posted movements whose posting date is from {@code from} to {@code to}, both included, by
     * posting date and then by when they were posted. Each carries the balance of its product in its warehouse after it.
     */
    List<StockMovementLine> movements(UUID organizationId, LocalDate from, LocalDate to, UUID warehouseId,
            UUID productId, int limit);

    /**
     * How many movements {@link #movements} would list, counting no further than {@code atMost}.
     * Far cheaper than the list, which works out every balance, so too large a report is refused at once.
     */
    int countMovements(UUID organizationId, LocalDate from, LocalDate to, UUID warehouseId, UUID productId,
            int atMost);
}
