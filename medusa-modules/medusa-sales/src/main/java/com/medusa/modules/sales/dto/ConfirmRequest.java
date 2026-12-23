package com.medusa.modules.sales.dto;

/**
 * @param partial when a line has not enough available stock: true confirms the order with what is
 *     available reserved, false (the default) refuses to confirm it
 */
public record ConfirmRequest(Boolean partial) {

    public boolean isPartial() {
        return Boolean.TRUE.equals(partial);
    }
}
