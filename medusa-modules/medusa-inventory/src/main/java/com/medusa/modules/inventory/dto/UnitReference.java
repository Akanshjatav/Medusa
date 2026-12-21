package com.medusa.modules.inventory.dto;

import com.medusa.modules.inventory.entity.UnitOfMeasure;
import java.util.UUID;

/** A unit as shown inside a product. */
public record UnitReference(UUID id, String code, String name, int decimalPlaces) {

    public static UnitReference from(UnitOfMeasure source) {
        return new UnitReference(source.getId(), source.getCode(), source.getName(), source.getDecimalPlaces());
    }
}
