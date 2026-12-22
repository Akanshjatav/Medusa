package com.medusa.modules.inventory.service;

import com.medusa.modules.inventory.api.ProductLookup;
import com.medusa.modules.inventory.api.ProductSummary;
import com.medusa.modules.inventory.api.ProductUnitSummary;
import com.medusa.modules.inventory.entity.Product;
import com.medusa.modules.inventory.entity.ProductUnit;
import com.medusa.modules.inventory.entity.UnitOfMeasure;
import com.medusa.modules.inventory.repository.ProductRepository;
import com.medusa.modules.inventory.repository.UnitOfMeasureRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** The product lookup that other modules use (decision 35). */
@Service
@Transactional(readOnly = true)
public class ProductLookupService implements ProductLookup {

    static final int MAX_IDS = 500;

    private final ProductRepository products;
    private final UnitOfMeasureRepository units;

    ProductLookupService(ProductRepository products, UnitOfMeasureRepository units) {
        this.products = products;
        this.units = units;
    }

    @Override
    public Optional<ProductSummary> find(UUID organizationId, UUID productId) {
        if (organizationId == null || productId == null) {
            return Optional.empty();
        }
        return findAll(organizationId, List.of(productId)).stream().findFirst();
    }

    @Override
    public List<ProductSummary> findAll(UUID organizationId, Collection<UUID> productIds) {
        Set<UUID> ids = new HashSet<>(productIds);
        ids.remove(null);
        if (ids.size() > MAX_IDS) {
            throw new IllegalArgumentException("At most " + MAX_IDS + " products at a time");
        }
        if (organizationId == null || ids.isEmpty()) {
            return List.of();
        }
        List<Product> found = products.findByOrganizationIdAndIdIn(organizationId, ids);
        Set<UUID> unitIds = new HashSet<>();
        for (Product product : found) {
            unitIds.add(product.getBaseUnitId());
            product.getUnits().forEach(unit -> unitIds.add(unit.getUnitId()));
        }
        Map<UUID, UnitOfMeasure> unitsById = units.findByOrganizationIdAndIdIn(organizationId, unitIds).stream()
                .collect(Collectors.toMap(UnitOfMeasure::getId, Function.identity()));
        return found.stream().map(product -> summary(product, unitsById)).toList();
    }

    private static ProductSummary summary(Product product, Map<UUID, UnitOfMeasure> unitsById) {
        List<ProductUnitSummary> productUnits = new ArrayList<>();
        productUnits.add(unit(unitsById.get(product.getBaseUnitId()), BigDecimal.ONE));
        for (ProductUnit unit : product.getUnits()) {
            productUnits.add(unit(unitsById.get(unit.getUnitId()), unit.getFactor()));
        }
        return new ProductSummary(product.getId(), product.getCode(), product.getName(), product.isActive(),
                product.getBaseUnitId(), productUnits);
    }

    private static ProductUnitSummary unit(UnitOfMeasure unit, BigDecimal factor) {
        return new ProductUnitSummary(unit.getId(), unit.getCode(), unit.getName(), factor, unit.getDecimalPlaces());
    }
}
