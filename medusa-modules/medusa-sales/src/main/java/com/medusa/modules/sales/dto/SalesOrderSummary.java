package com.medusa.modules.sales.dto;

import com.medusa.modules.sales.domain.SalesOrderStatus;
import java.util.UUID;

public record SalesOrderSummary(UUID id, String number, SalesOrderStatus status) {
}
