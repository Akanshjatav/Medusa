package com.medusa.modules.procurement.service;

import com.medusa.contracts.module.ConfigurationReader;
import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ProductUnitSummary;
import com.medusa.modules.procurement.ProcurementModule;
import com.medusa.modules.procurement.dto.ProductReference;
import com.medusa.modules.procurement.dto.SupplierReference;
import com.medusa.modules.procurement.dto.UnitReference;
import com.medusa.modules.procurement.dto.WarehouseReference;
import com.medusa.modules.supplier.api.SupplierLookup;
import com.medusa.modules.supplier.api.SupplierNotUsableException;
import com.medusa.modules.warehouse.api.WarehouseLookup;
import com.medusa.modules.warehouse.api.WarehouseNotUsableException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.Currency;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/**
 * Checks and describes what belongs to other modules: suppliers, warehouses, products and units.
 * Only through their published APIs (decision 35).
 */
@Component
class References {

    private final SupplierLookup suppliers;
    private final WarehouseLookup warehouses;
    private final ProductLookup products;
    private final ConfigurationReader configuration;

    References(SupplierLookup suppliers, WarehouseLookup warehouses, ProductLookup products,
            ConfigurationReader configuration) {
        this.suppliers = suppliers;
        this.warehouses = warehouses;
        this.products = products;
        this.configuration = configuration;
    }

    /** A line as asked for, before it is checked. */
    record Line(UUID productId, UUID unitId, BigDecimal quantity) {
    }

    void requireActiveSupplier(UUID organizationId, UUID supplierId) {
        try {
            suppliers.requireActive(organizationId, supplierId);
        } catch (SupplierNotUsableException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        }
    }

    void requireActiveWarehouse(UUID organizationId, UUID warehouseId) {
        try {
            warehouses.requireActive(organizationId, warehouseId);
        } catch (WarehouseNotUsableException e) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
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

    /** The currency asked for, or the organization's default; upper case and known. */
    String currency(UUID organizationId, String requested) {
        String code = requested == null || requested.isBlank()
                ? configuration.getString(ProcurementModule.DEFAULT_CURRENCY, organizationId)
                : requested;
        code = code.strip().toUpperCase(Locale.ROOT);
        try {
            return Currency.getInstance(code).getCurrencyCode();
        } catch (IllegalArgumentException e) {
            throw refused("There is no currency " + code + ".");
        }
    }

    /** Quantity times price, rounded half up to the currency's usual decimals. */
    static BigDecimal amount(BigDecimal quantity, BigDecimal price, String currency) {
        int digits = Math.max(Currency.getInstance(currency).getDefaultFractionDigits(), 0);
        return quantity.multiply(price).setScale(digits, RoundingMode.HALF_UP);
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
        return (product == null ? java.util.Optional.<ProductUnitSummary>empty() : product.unit(unitId))
                .map(unit -> new UnitReference(unitId, unit.code(), unit.name()))
                .orElse(new UnitReference(unitId, null, null));
    }

    WarehouseReference warehouse(UUID organizationId, UUID id) {
        return warehouses.find(organizationId, id)
                .map(found -> new WarehouseReference(id, found.code(), found.name(), found.active()))
                .orElse(new WarehouseReference(id, null, null, false));
    }

    SupplierReference supplier(UUID organizationId, UUID id) {
        return suppliers.find(organizationId, id)
                .map(found -> new SupplierReference(id, found.code(), found.name(), found.active()))
                .orElse(new SupplierReference(id, null, null, false));
    }

    static ResponseStatusException refused(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }

    static ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
