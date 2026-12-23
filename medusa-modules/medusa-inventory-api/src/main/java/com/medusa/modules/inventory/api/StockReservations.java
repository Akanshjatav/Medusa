package com.medusa.modules.inventory.api;

import com.medusa.contracts.security.AuthenticatedUser;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Stock set aside for another module's business operation, such as a sales order, and issued from
 * there later (decision 38). Available stock is on hand minus reserved and held stock (decision 44);
 * Inventory's own issues and adjustments cannot take reserved or held stock.
 *
 * <p>The changing methods must be called inside the caller's database transaction and join it, like
 * {@link StockReceiving}. They lock the stock they touch, so concurrent callers wait for each other
 * and can never reserve or issue the same stock twice. The caller checks its own permissions.
 */
public interface StockReservations {

    /**
     * What is on hand, reserved and available of each product in the warehouse. A product with no
     * stock there is listed with zeros; one of another organization is left out.
     */
    List<AvailableStock> availability(AuthenticatedUser caller, UUID warehouseId, Collection<UUID> productIds);

    /**
     * Sets each holder's reservation to the quantity asked for. Asking again for the same changes
     * nothing, and asking for less gives stock back, so this is safe to repeat.
     *
     * @throws StockCommandRefusedException NOT_ENOUGH_STOCK when a line cannot be reserved in full
     *     and the request is not partial; NOT_ALLOWED for a bad warehouse, product, unit, quantity or
     *     holder. Nothing was changed.
     */
    List<ReservedStock> reserve(AuthenticatedUser caller, StockReservationRequest request);

    /** Gives the holders' reserved stock back. Holders without a reservation are ignored. */
    void release(AuthenticatedUser caller, Collection<String> holders);

    /** The holders' reservations in base units; holders without one are left out. */
    List<ReservedStock> reservations(AuthenticatedUser caller, Collection<String> holders);

    /**
     * Posts an issue of reserved stock, once per {@link StockIssue#key()}. Called again with the same
     * key and content, it posts nothing and returns the first result.
     *
     * @throws StockCommandRefusedException NOT_ALLOWED when a line asks for more than its holder has
     *     reserved, or for a bad warehouse, unit or quantity; KEY_REUSED when the key was used with
     *     other content. Nothing was posted.
     */
    IssuedStock issue(AuthenticatedUser caller, StockIssue issue);
}
