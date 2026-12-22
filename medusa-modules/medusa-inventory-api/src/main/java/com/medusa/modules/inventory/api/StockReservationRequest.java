package com.medusa.modules.inventory.api;

import java.util.List;
import java.util.UUID;

/**
 * Reservations in one warehouse, made together.
 *
 * @param partial when there is not enough available stock for a line: true reserves what there is,
 *     false refuses the whole request
 * @param lines one to 200, each holder once
 */
public record StockReservationRequest(UUID warehouseId, boolean partial, List<ReservationLine> lines) {

    public StockReservationRequest {
        lines = List.copyOf(lines);
    }
}
