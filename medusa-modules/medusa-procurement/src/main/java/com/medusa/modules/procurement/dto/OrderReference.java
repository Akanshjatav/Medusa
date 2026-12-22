package com.medusa.modules.procurement.dto;

import com.medusa.modules.procurement.domain.PurchaseOrderStatus;
import java.util.UUID;

public record OrderReference(UUID id, String number, PurchaseOrderStatus status) {
}
