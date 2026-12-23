package com.medusa.modules.inventory.service;

import com.medusa.modules.inventory.dto.ProductReference;
import com.medusa.modules.inventory.dto.StockDocumentLineResponse;
import com.medusa.modules.inventory.dto.StockDocumentResponse;
import com.medusa.modules.inventory.dto.UnitReference;
import com.medusa.modules.inventory.dto.WarehouseReference;
import com.medusa.modules.inventory.entity.Product;
import com.medusa.modules.inventory.entity.StockDocument;
import com.medusa.modules.inventory.entity.StockDocumentLine;
import com.medusa.modules.inventory.entity.UnitOfMeasure;
import com.medusa.modules.inventory.repository.ProductRepository;
import com.medusa.modules.inventory.repository.QuantityById;
import com.medusa.modules.inventory.repository.StockDocumentLineRepository;
import com.medusa.modules.inventory.repository.StockDocumentRepository;
import com.medusa.modules.inventory.repository.UnitOfMeasureRepository;
import com.medusa.modules.warehouse.api.WarehouseLookup;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Builds stock answers for one organization, with the names of products, units and warehouses. */
@Component
class StockViews {

    private final StockDocumentRepository documents;
    private final StockDocumentLineRepository lines;
    private final ProductRepository products;
    private final UnitOfMeasureRepository units;
    private final WarehouseLookup warehouses;

    StockViews(
            StockDocumentRepository documents,
            StockDocumentLineRepository lines,
            ProductRepository products,
            UnitOfMeasureRepository units,
            WarehouseLookup warehouses) {
        this.documents = documents;
        this.lines = lines;
        this.products = products;
        this.units = units;
        this.warehouses = warehouses;
    }

    /** The caller has checked the permission. */
    StockDocumentResponse document(UUID organization, UUID id) {
        StockDocument document = documents.findByIdAndOrganizationId(id, organization)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such stock document."));
        List<StockDocumentLine> documentLines = lines.findByDocumentIdOrderByLineNumber(document.getId());
        Names names = names(organization, documentLines.stream().map(StockDocumentLine::getProductId)
                .collect(Collectors.toSet()), Set.of(document.getWarehouseId()));
        Map<UUID, UnitOfMeasure> enteredUnits = byId(units.findByOrganizationIdAndIdIn(organization,
                documentLines.stream().map(StockDocumentLine::getUnitId).collect(Collectors.toSet())),
                UnitOfMeasure::getId);
        Map<UUID, BigDecimal> reversed = lines.reversedByLine(document.getId()).stream()
                .collect(Collectors.toMap(QuantityById::getId, QuantityById::getQuantity));
        List<StockDocumentLineResponse> lineResponses = documentLines.stream()
                .map(line -> new StockDocumentLineResponse(line.getLineNumber(), names.product(line.getProductId()),
                        line.getDirection(), line.getQuantity(), UnitReference.from(enteredUnits.get(line.getUnitId())),
                        line.getBaseQuantity(), names.baseUnit(line.getProductId()),
                        reversed.getOrDefault(line.getId(), BigDecimal.ZERO)))
                .toList();
        List<UUID> reversedBy = documents.findByReversesIdAndOrganizationIdOrderByPostedAtAscIdAsc(id, organization)
                .stream().map(StockDocument::getId).toList();
        boolean whollyReversed = documentLines.stream().allMatch(line ->
                line.getBaseQuantity().compareTo(reversed.getOrDefault(line.getId(), BigDecimal.ZERO)) == 0);
        return new StockDocumentResponse(document.getId(), document.getType(), document.getStatus(),
                document.getReversesId(), reversedBy, whollyReversed, document.isMadeByModule(),
                names.warehouse(document.getWarehouseId()), document.getReference(), document.getNote(),
                document.getPostingDate(), document.getPostedAt(), document.getPostedBy(), document.getCancelledAt(),
                document.getCancelledBy(), document.getCreatedAt(), document.getCreatedBy(), lineResponses);
    }

    Names names(UUID organization, Collection<UUID> productIds, Collection<UUID> warehouseIds) {
        Map<UUID, Product> productsById = productIds.isEmpty()
                ? Map.of()
                : byId(products.findByOrganizationIdAndIdIn(organization, productIds), Product::getId);
        Map<UUID, UnitOfMeasure> unitsById = productsById.isEmpty()
                ? Map.of()
                : byId(units.findByOrganizationIdAndIdIn(organization, productsById.values().stream()
                        .map(Product::getBaseUnitId).collect(Collectors.toSet())), UnitOfMeasure::getId);
        Map<UUID, WarehouseReference> warehousesById = new HashMap<>();
        for (UUID id : warehouseIds) {
            // A warehouse is never deleted, so the lookup always finds it; the fallback only keeps a
            // list readable if that ever changes.
            warehousesById.put(id, warehouses.find(organization, id).map(WarehouseReference::from)
                    .orElse(new WarehouseReference(id, null, null, false)));
        }
        return new Names(productsById, unitsById, warehousesById);
    }

    private static <T> Map<UUID, T> byId(List<T> items, Function<T, UUID> id) {
        return items.stream().collect(Collectors.toMap(id, Function.identity()));
    }

    record Names(Map<UUID, Product> products, Map<UUID, UnitOfMeasure> units,
            Map<UUID, WarehouseReference> warehouses) {

        ProductReference product(UUID id) {
            return ProductReference.from(products.get(id));
        }

        UnitReference baseUnit(UUID productId) {
            return UnitReference.from(units.get(products.get(productId).getBaseUnitId()));
        }

        WarehouseReference warehouse(UUID id) {
            return warehouses.get(id);
        }
    }
}
