package com.medusa.modules.inventory.api;

import com.medusa.contracts.security.AuthenticatedUser;

/**
 * Lets another module receive stock as part of its own business operation, such as a goods
 * receipt of a purchase order (decision 35).
 *
 * <p>It must be called inside the caller's database transaction and joins it: the stock is posted
 * when that transaction commits and not at all when it rolls back. The caller checks its own
 * permissions; this does not ask for Inventory's.
 */
public interface StockReceiving {

    /**
     * Posts a stock receipt, once per {@link StockReceipt#key()}. Called again with the same key
     * and content, it posts nothing and returns the first result.
     *
     * @throws StockCommandRefusedException when the receipt cannot be posted; nothing was posted
     * @throws RuntimeException of the transaction manager when there is no transaction to join
     */
    ReceivedStock receive(AuthenticatedUser caller, StockReceipt receipt);
}
