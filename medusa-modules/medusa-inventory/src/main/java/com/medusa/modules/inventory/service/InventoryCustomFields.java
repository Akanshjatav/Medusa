package com.medusa.modules.inventory.service;

import com.medusa.contracts.metadata.CustomizableEntities;
import com.medusa.contracts.metadata.CustomizableEntity;
import com.medusa.modules.inventory.InventoryModule;
import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Products may have custom fields (decision 32). Their values are JSON on the product row. */
@Component
class InventoryCustomFields implements CustomizableEntities {

    static final String PRODUCT = "inventory.product";

    /** What a product is made of already, so no custom field may be called that. */
    private static final Set<String> PRODUCT_FIELDS = Set.of("id", "organizationId", "code", "name", "description",
            "active", "category", "categoryId", "baseUnit", "baseUnitId", "defaultWarehouse", "defaultWarehouseId",
            "units", "customAttributes", "createdAt", "updatedAt", "createdBy", "version", "onHand", "stock",
            "quantity");

    private final JdbcClient jdbc;

    InventoryCustomFields(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public String moduleId() {
        return InventoryModule.ID;
    }

    @Override
    public List<CustomizableEntity> entities() {
        return List.of(new CustomizableEntity(PRODUCT, "Product", PRODUCT_FIELDS));
    }

    @Override
    public long countRejected(String entityKey, String fieldKey, Predicate<Object> accepted) {
        if (!PRODUCT.equals(entityKey)) {
            throw new IllegalArgumentException("Not an entity of Inventory: " + entityKey);
        }
        return jdbc.sql("""
                select jsonb_typeof(custom_attributes -> :key) as kind, custom_attributes ->> :key as value
                from inventory_products where custom_attributes -> :key is not null""")
                .param("key", fieldKey)
                .query((rs, row) -> switch (rs.getString("kind")) {
                    case "string" -> rs.getString("value");
                    case "number" -> new BigDecimal(rs.getString("value"));
                    case "boolean" -> Boolean.valueOf(rs.getString("value"));
                    default -> List.of(); // an object, array or null, which no field accepts
                })
                .stream().filter(value -> !accepted.test(value)).count();
    }
}
