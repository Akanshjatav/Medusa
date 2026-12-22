package com.medusa.modules.inventory.service;

import com.medusa.contracts.audit.AuditRecorder;
import com.medusa.contracts.metadata.CustomAttributes;
import com.medusa.contracts.metadata.CustomFieldDefinition;
import com.medusa.contracts.metadata.InvalidCustomAttributesException;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.inventory.InventoryModule;
import com.medusa.modules.inventory.domain.Quantities;
import com.medusa.modules.inventory.dto.CategoryReference;
import com.medusa.modules.inventory.dto.CreateProductRequest;
import com.medusa.modules.inventory.dto.PageResponse;
import com.medusa.modules.inventory.dto.ProductListItem;
import com.medusa.modules.inventory.dto.ProductResponse;
import com.medusa.modules.inventory.dto.ProductUnitRequest;
import com.medusa.modules.inventory.dto.ProductUnitResponse;
import com.medusa.modules.inventory.dto.UnitReference;
import com.medusa.modules.inventory.dto.UpdateProductRequest;
import com.medusa.modules.inventory.dto.WarehouseReference;
import com.medusa.modules.inventory.entity.Product;
import com.medusa.modules.inventory.entity.ProductCategory;
import com.medusa.modules.inventory.entity.ProductUnit;
import com.medusa.modules.inventory.entity.UnitOfMeasure;
import com.medusa.modules.inventory.repository.ProductCategoryRepository;
import com.medusa.modules.inventory.repository.ProductRepository;
import com.medusa.modules.inventory.repository.UnitOfMeasureRepository;
import com.medusa.modules.warehouse.api.WarehouseLookup;
import com.medusa.modules.warehouse.api.WarehouseNotUsableException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/**
 * Products of the caller's own organization. Every change is audited. Warehouses are checked only
 * through {@link WarehouseLookup}, Warehouse's published API (decision 25).
 */
@Service
public class ProductService {

    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final ProductCategoryRepository categories;
    private final WarehouseLookup warehouses;
    private final AuditRecorder audit;
    private final CustomAttributes customAttributes;

    ProductService(
            ProductRepository products,
            UnitOfMeasureRepository units,
            ProductCategoryRepository categories,
            WarehouseLookup warehouses,
            AuditRecorder audit,
            CustomAttributes customAttributes) {
        this.products = products;
        this.units = units;
        this.categories = categories;
        this.warehouses = warehouses;
        this.audit = audit;
        this.customAttributes = customAttributes;
    }

    /**
     * @param active null for all products
     * @param categoryId null for every category
     */
    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_READ + "')")
    @Transactional(readOnly = true)
    public PageResponse<ProductListItem> list(AuthenticatedUser caller, int page, int size, String search,
            Boolean active, UUID categoryId, Sort sort) {
        UUID organization = caller.organizationId();
        Page<Product> found = products.search(
                organization, active, categoryId, Texts.containing(search), PageRequest.of(page, size, sort));
        Map<UUID, UnitOfMeasure> unitsById = unitsById(organization,
                found.stream().map(Product::getBaseUnitId).collect(Collectors.toSet()));
        Map<UUID, ProductCategory> categoriesById = categoriesById(organization,
                found.stream().map(Product::getCategoryId).filter(Objects::nonNull).collect(Collectors.toSet()));
        List<CustomFieldDefinition> fields = customAttributes.published(InventoryCustomFields.PRODUCT);
        return PageResponse.from(found, product -> new ProductListItem(
                product.getId(), product.getCode(), product.getName(), product.isActive(),
                product.getCategoryId() == null ? null : CategoryReference.from(categoriesById.get(product.getCategoryId())),
                UnitReference.from(unitsById.get(product.getBaseUnitId())),
                CustomAttributes.visible(fields, product.getCustomAttributes())));
    }

    /** A product of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_READ + "')")
    @Transactional(readOnly = true)
    public ProductResponse get(AuthenticatedUser caller, UUID id) {
        return response(find(caller, id));
    }

    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_MANAGE + "')")
    @Transactional
    public ProductResponse create(AuthenticatedUser caller, CreateProductRequest request) {
        UUID organization = caller.organizationId();
        String code = Texts.code(request.code());
        if (products.existsByOrganizationIdAndCode(organization, code)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Another product already has this code.");
        }
        UnitOfMeasure baseUnit = units.findByIdAndOrganizationId(request.baseUnitId(), organization)
                .orElseThrow(() -> unusable("The base unit does not exist."));
        Product product = new Product(organization, caller.id(), code, baseUnit.getId());
        product.describe(request.name().strip(), Texts.optional(request.description()),
                checkedCategory(organization, request.categoryId()),
                checkedWarehouse(organization, request.defaultWarehouseId()));
        product.replaceUnits(checkedUnits(organization, baseUnit, request.units()));
        product.setCustomAttributes(checkedAttributes(Map.of(),
                request.customAttributes() == null ? Map.of() : request.customAttributes()));
        product = products.saveAndFlush(product);
        audit.record(caller, "inventory.product.created", target(product),
                "code " + code + ", base unit " + baseUnit.getCode());
        return response(product);
    }

    /** A default warehouse deactivated since it was chosen may stay; a newly chosen one must be active. */
    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_MANAGE + "')")
    @Transactional
    public ProductResponse update(AuthenticatedUser caller, UUID id, UpdateProductRequest request) {
        UUID organization = caller.organizationId();
        Product product = find(caller, id);
        UUID warehouse = Objects.equals(request.defaultWarehouseId(), product.getDefaultWarehouseId())
                ? product.getDefaultWarehouseId()
                : checkedWarehouse(organization, request.defaultWarehouseId());
        UnitOfMeasure baseUnit = units.findByIdAndOrganizationId(product.getBaseUnitId(), organization).orElseThrow();
        product.describe(request.name().strip(), Texts.optional(request.description()),
                checkedCategory(organization, request.categoryId()), warehouse);
        product.replaceUnits(checkedUnits(organization, baseUnit, request.units()));
        if (request.customAttributes() != null) {
            product.setCustomAttributes(checkedAttributes(product.getCustomAttributes(), request.customAttributes()));
        }
        product = products.saveAndFlush(product);
        audit.record(caller, "inventory.product.updated", target(product), null);
        return response(product);
    }

    /** Changing to the state it already has does nothing and records nothing. */
    @PreAuthorize("hasAuthority('" + InventoryModule.CATALOG_MANAGE + "')")
    @Transactional
    public ProductResponse setActive(AuthenticatedUser caller, UUID id, boolean active) {
        Product product = find(caller, id);
        if (product.isActive() != active) {
            product.setActive(active);
            product = products.saveAndFlush(product);
            audit.record(caller, active ? "inventory.product.activated" : "inventory.product.deactivated",
                    target(product), null);
        }
        return response(product);
    }

    private UUID checkedCategory(UUID organization, UUID categoryId) {
        if (categoryId != null && categories.findByIdAndOrganizationId(categoryId, organization).isEmpty()) {
            throw unusable("The category does not exist.");
        }
        return categoryId;
    }

    private UUID checkedWarehouse(UUID organization, UUID warehouseId) {
        if (warehouseId == null) {
            return null;
        }
        try {
            return warehouses.requireActive(organization, warehouseId).id();
        } catch (WarehouseNotUsableException exception) {
            throw unusable(switch (exception.reason()) {
                case NOT_FOUND -> "The default warehouse does not exist.";
                case INACTIVE -> "The default warehouse is inactive.";
            });
        }
    }

    /** Each unit once, never the base unit, and each factor no finer than the base unit allows. */
    private List<ProductUnit> checkedUnits(UUID organization, UnitOfMeasure baseUnit, List<ProductUnitRequest> requested) {
        if (requested == null || requested.isEmpty()) {
            return List.of();
        }
        Set<UUID> seen = new HashSet<>();
        for (ProductUnitRequest unit : requested) {
            if (unit.unitId().equals(baseUnit.getId())) {
                throw unusable("The base unit cannot also be another unit of the product.");
            }
            if (!seen.add(unit.unitId())) {
                throw unusable("Each unit can be given only once.");
            }
            if (!Quantities.fits(unit.factor(), baseUnit.getDecimalPlaces())) {
                throw unusable("The factor " + unit.factor().stripTrailingZeros().toPlainString() + " is finer than "
                        + baseUnit.getCode() + " allows (" + baseUnit.getDecimalPlaces() + " decimal places).");
            }
        }
        if (units.findByOrganizationIdAndIdIn(organization, seen).size() != seen.size()) {
            throw unusable("One of the units does not exist.");
        }
        List<ProductUnit> result = new ArrayList<>();
        for (ProductUnitRequest unit : requested) {
            result.add(new ProductUnit(organization, unit.unitId(), unit.factor().setScale(Quantities.SCALE)));
        }
        return result;
    }

    private Map<String, Object> checkedAttributes(Map<String, Object> stored, Map<String, Object> submitted) {
        try {
            return customAttributes.apply(InventoryCustomFields.PRODUCT, stored, submitted);
        } catch (InvalidCustomAttributesException exception) {
            throw unusable(exception.getMessage());
        }
    }

    private ProductResponse response(Product product) {
        UUID organization = product.getOrganizationId();
        Map<UUID, UnitOfMeasure> unitsById = unitsById(organization, Stream.concat(
                Stream.of(product.getBaseUnitId()), product.getUnits().stream().map(ProductUnit::getUnitId))
                .collect(Collectors.toSet()));
        CategoryReference category = product.getCategoryId() == null ? null
                : categories.findByIdAndOrganizationId(product.getCategoryId(), organization)
                        .map(CategoryReference::from).orElseThrow();
        WarehouseReference warehouse = product.getDefaultWarehouseId() == null ? null
                : warehouses.find(organization, product.getDefaultWarehouseId())
                        .map(WarehouseReference::from).orElse(null);
        List<ProductUnitResponse> otherUnits = product.getUnits().stream()
                .map(unit -> new ProductUnitResponse(UnitReference.from(unitsById.get(unit.getUnitId())),
                        unit.getFactor().setScale(Quantities.SCALE)))
                .toList();
        return new ProductResponse(product.getId(), product.getCode(), product.getName(), product.getDescription(),
                product.isActive(), category, UnitReference.from(unitsById.get(product.getBaseUnitId())), warehouse,
                otherUnits, CustomAttributes.visible(customAttributes.published(InventoryCustomFields.PRODUCT),
                        product.getCustomAttributes()), product.getCreatedAt(), product.getUpdatedAt(), product.getCreatedBy());
    }

    private Map<UUID, UnitOfMeasure> unitsById(UUID organization, Set<UUID> ids) {
        return ids.isEmpty() ? Map.of() : units.findByOrganizationIdAndIdIn(organization, ids).stream()
                .collect(Collectors.toMap(UnitOfMeasure::getId, Function.identity()));
    }

    private Map<UUID, ProductCategory> categoriesById(UUID organization, Set<UUID> ids) {
        return ids.isEmpty() ? Map.of() : categories.findByOrganizationIdAndIdIn(organization, ids).stream()
                .collect(Collectors.toMap(ProductCategory::getId, Function.identity()));
    }

    private Product find(AuthenticatedUser caller, UUID id) {
        return products.findByIdAndOrganizationId(id, caller.organizationId())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such product."));
    }

    private static ResponseStatusException unusable(String message) {
        return new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT, message);
    }

    private static String target(Product product) {
        return "inventory-product:" + product.getId();
    }
}
