package com.medusa.modules.procurement.api;

import com.medusa.contracts.security.AuthenticatedUser;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** What Procurement offers for planning stock (decision 48). */
public interface PurchaseSupply {

    /**
     * Stock on its way to the warehouse, for each of the products that has any. The caller checks
     * its own permissions first. At most 500 products.
     */
    List<IncomingStock> incoming(UUID organizationId, UUID warehouseId, Collection<UUID> productIds);

    /**
     * Makes a draft requisition, inside the caller's transaction, as the caller: it needs the
     * permission to manage requisitions, and the lines are checked as for one made by hand.
     *
     * @throws org.springframework.security.access.AccessDeniedException without that permission
     * @throws RuntimeException with a message safe to show, when the draft breaks a rule
     */
    RaisedRequisition raise(AuthenticatedUser caller, RequisitionDraft draft);
}
