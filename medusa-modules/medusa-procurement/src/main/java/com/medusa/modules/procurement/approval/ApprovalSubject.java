package com.medusa.modules.procurement.approval;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * What is about to be approved or rejected.
 *
 * @param kind        a requisition or a purchase order
 * @param authorId    who created it
 * @param submitterId who submitted it, the last time
 * @param total       the order total; null for a requisition
 * @param currency    the order currency; null for a requisition
 * @param supplierId  null for a requisition
 */
public record ApprovalSubject(
        Kind kind,
        UUID id,
        UUID organizationId,
        String number,
        UUID authorId,
        UUID submitterId,
        BigDecimal total,
        String currency,
        UUID supplierId) {

    public enum Kind {
        REQUISITION,
        PURCHASE_ORDER
    }
}
