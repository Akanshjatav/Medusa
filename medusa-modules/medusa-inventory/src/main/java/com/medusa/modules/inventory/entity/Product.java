package com.medusa.modules.inventory.entity;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.ColumnTransformer;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.annotations.UuidGenerator;

/**
 * A product of one organization. Its code and base unit never change, because stock is recorded
 * in the base unit from Phase 3 on. The default warehouse is an ID owned by medusa-warehouse.
 */
@Entity
@Table(name = "inventory_products")
public class Product {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(nullable = false, updatable = false)
    private UUID organizationId;

    @Column(nullable = false, updatable = false)
    private String code;

    @Column(nullable = false)
    private String name;

    private String description;

    private UUID categoryId;

    @Column(nullable = false, updatable = false)
    private UUID baseUnitId;

    private UUID defaultWarehouseId;

    @Column(nullable = false)
    private boolean active;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(name = "inventory_product_units", joinColumns = @JoinColumn(name = "product_id"))
    private List<ProductUnit> units = new ArrayList<>();

    /** Values of custom fields by key, as {@code CustomAttributes} checked them (decision 32). */
    @Convert(converter = CustomAttributesConverter.class)
    @ColumnTransformer(write = "cast(? as jsonb)")
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, Object> customAttributes = new LinkedHashMap<>();

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    @Column(nullable = false, updatable = false)
    private UUID createdBy;

    protected Product() {
    }

    /** New products are active. @param code already upper case */
    public Product(UUID organizationId, UUID createdBy, String code, UUID baseUnitId) {
        this.organizationId = organizationId;
        this.createdBy = createdBy;
        this.code = code;
        this.baseUnitId = baseUnitId;
        this.active = true;
    }

    /** The fields that may change. The caller has checked the IDs belong to the organization. */
    public void describe(String name, String description, UUID categoryId, UUID defaultWarehouseId) {
        this.name = name;
        this.description = description;
        this.categoryId = categoryId;
        this.defaultWarehouseId = defaultWarehouseId;
    }

    /** Replaces the other units. The caller has checked each one against the base unit. */
    public void replaceUnits(Collection<ProductUnit> units) {
        this.units.clear();
        this.units.addAll(units);
    }

    public void setCustomAttributes(Map<String, Object> values) {
        this.customAttributes = new LinkedHashMap<>(values);
    }

    public Map<String, Object> getCustomAttributes() {
        return Collections.unmodifiableMap(customAttributes);
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public UUID getId() {
        return id;
    }

    public UUID getOrganizationId() {
        return organizationId;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public UUID getCategoryId() {
        return categoryId;
    }

    public UUID getBaseUnitId() {
        return baseUnitId;
    }

    public UUID getDefaultWarehouseId() {
        return defaultWarehouseId;
    }

    public boolean isActive() {
        return active;
    }

    public List<ProductUnit> getUnits() {
        return List.copyOf(units);
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public UUID getCreatedBy() {
        return createdBy;
    }
}
