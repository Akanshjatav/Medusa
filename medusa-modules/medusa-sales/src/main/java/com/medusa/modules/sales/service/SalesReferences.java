package com.medusa.modules.sales.service;

import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ProductUnitSummary;
import com.medusa.modules.sales.dto.ProductReference;
import com.medusa.modules.sales.dto.UnitReference;
import com.medusa.modules.sales.dto.WarehouseReference;
import com.medusa.modules.warehouse.api.WarehouseLookup;
import com.medusa.modules.warehouse.api.WarehouseNotUsableException;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Checks and describes what belongs to Warehouse and Inventory, only through their published APIs. */
@Component
class SalesReferences {

    private final WarehouseLookup warehouses;
    private final ProductLookup products;

    SalesReferences(WarehouseLookup warehouses, ProductLookup products) {
        this.warehouses = warehouses;
        this.products = products;
    }

    /** A line as asked for, before it is checked. */
    record Line(UUID productId, UUID unitId, BigDecimal quantity) {
    }

    void requireActiveWarehouse(UUID organizationId, UUID warehouseId) {
        try {
            warehouses.requireActive(organizationId, warehouseId);
        } catch (WarehouseNotUsableException e) {
            throw refused(e.getMessage());
        }
    }

    /**
     * Every product exists and is active, is counted in the line's unit, and the quantity has no more
     * decimals than the unit allows.
     */
    void requireUsableLines(UUID organizationId, List<Line> lines) {
        Map<UUID, ProductSummary> known = products(organizationId, lines.stream().map(Line::productId).toList());
        for (int index = 0; index < lines.size(); index++) {
            Line line = lines.get(index);
            String where = "Line " + (index + 1) + ": ";
            ProductSummary product = known.get(line.productId());
            if (product == null) {
                throw refused(where + "the product does not exist.");
            }
            if (!product.active()) {
                throw refused(where + "product " + product.code() + " is inactive.");
            }
            ProductUnitSummary unit = product.unit(line.unitId()).orElseThrow(
                    () -> refused(where + "product " + product.code() + " is not counted in that unit."));
            if (line.quantity().stripTrailingZeros().scale() > unit.decimalPlaces()) {
                throw refused(where + "a quantity in " + unit.code() + " may have at most "
                        + unit.decimalPlaces() + " decimals.");
            }
        }
    }

    Map<UUID, ProductSummary> products(UUID organizationId, Collection<UUID> ids) {
        return products.findAll(organizationId, ids.stream().distinct().toList()).stream()
                .collect(Collectors.toMap(ProductSummary::id, Function.identity()));
    }

    static ProductReference product(Map<UUID, ProductSummary> known, UUID id) {
        ProductSummary product = known.get(id);
        return product == null ? new ProductReference(id, null, null, false)
                : new ProductReference(id, product.code(), product.name(), product.active());
    }

    static UnitReference unit(Map<UUID, ProductSummary> known, UUID productId, UUID unitId) {
        ProductSummary product = known.get(productId);
        return (product == null ? Optional.<ProductUnitSummary>empty() : product.unit(unitId))
                .map(unit -> new UnitReference(unitId, unit.code(), unit.name()))
                .orElse(new UnitReference(unitId, null, null));
    }

    /** Null when the product is unknown. */
    static UnitReference baseUnit(Map<UUID, ProductSummary> known, UUID productId) {
        ProductSummary product = known.get(productId);
        return product == null ? null : unit(known, productId, product.baseUnitId());
    }

    WarehouseReference warehouse(UUID organizationId, UUID id) {
        return warehouses.find(organizationId, id)
                .map(found -> new WarehouseReference(id, found.code(), found.name(), found.active()))
                .orElse(new WarehouseReference(id, null, null, false));
    }

    static ResponseStatusException refused(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
