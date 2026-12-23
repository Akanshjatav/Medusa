package com.medusa.modules.inventory.api;

import com.medusa.contracts.security.AuthenticatedUser;
import java.util.Collection;
import java.util.List;

/**
 * Parts of on-hand stock that may not be used for now: waiting for inspection or blocked (decision
 * 44). Held stock cannot be reserved or issued; available stock is on hand minus reserved, inspection
 * and blocked. Every change is kept in the hold history with who made it.
 *
 * <p>The changing methods must be called inside the caller's database transaction and join it, like
 * {@link StockReservations}. They lock the stock they touch, so concurrent callers wait for each other
 * and can never hold, reserve or issue the same stock twice. The caller checks its own permissions.
 */
public interface StockHolds {

    /**
     * Sets each holder's hold to the quantity and state asked for. Stock already held by the holder
     * counts as its own, so asking again changes nothing and this is safe to repeat; a holder may move
     * from inspection to blocked. Zero ends the hold.
     *
     * @throws StockCommandRefusedException NOT_ENOUGH_STOCK when a line cannot be held in full and the
     *     request is not partial; NOT_ALLOWED for a bad warehouse, product, unit, quantity or holder.
     *     Nothing was changed.
     */
    List<HeldStock> hold(AuthenticatedUser caller, StockHoldRequest request);

    /**
     * Makes the holders' stock available again. Holders without a hold are ignored, so this is safe to
     * repeat.
     *
     * @param note kept in the history; optional
     */
    void release(AuthenticatedUser caller, Collection<String> holders, String note);

    /** The holders' holds in base units; holders without one are left out. */
    List<HeldStock> holds(AuthenticatedUser caller, Collection<String> holders);

    /**
     * Posts an issue of held stock, once per {@link StockScrap#key()}. Called again with the same key
     * and content, it posts nothing and returns the first result.
     *
     * @throws StockCommandRefusedException NOT_ALLOWED when a line asks for more than its holder holds,
     *     or for a bad warehouse, unit or quantity; KEY_REUSED when the key was used with other
     *     content. Nothing was posted.
     */
    IssuedStock scrap(AuthenticatedUser caller, StockScrap scrap);
}
