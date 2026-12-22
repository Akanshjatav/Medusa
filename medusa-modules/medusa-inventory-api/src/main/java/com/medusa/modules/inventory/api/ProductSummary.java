package com.medusa.modules.inventory.api;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * What other modules may know about a product.
 *
 * @param code permanent, unique within the organization, upper case
 * @param units the base unit first, then the product's other units; only these may be used for it
 */
public record ProductSummary(UUID id, String code, String name, boolean active, UUID baseUnitId,
        List<ProductUnitSummary> units) {

    public ProductSummary {
        units = List.copyOf(units);
    }

    public Optional<ProductUnitSummary> unit(UUID unitId) {
        return units.stream().filter(unit -> unit.unitId().equals(unitId)).findFirst();
    }
}
