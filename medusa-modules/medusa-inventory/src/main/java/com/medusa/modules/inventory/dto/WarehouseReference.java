package com.medusa.modules.inventory.dto;

import com.medusa.modules.warehouse.api.WarehouseSummary;
import java.util.UUID;

/** A warehouse as Warehouse's published lookup describes it. */
public record WarehouseReference(UUID id, String code, String name, boolean active) {

    public static WarehouseReference from(WarehouseSummary source) {
        return new WarehouseReference(source.id(), source.code(), source.name(), source.active());
    }
}
