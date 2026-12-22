package com.medusa.modules.procurement.dto;

import com.medusa.modules.procurement.domain.RequisitionStatus;
import java.util.UUID;

public record RequisitionReference(UUID id, String number, RequisitionStatus status) {
}
