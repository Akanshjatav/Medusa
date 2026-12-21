package com.medusa.modules.inventory.dto;

import java.math.BigDecimal;

/** @param factor base units in one {@code unit} */
public record ProductUnitResponse(UnitReference unit, BigDecimal factor) {
}
