package com.medusa.modules.inventory.repository;

import com.medusa.modules.inventory.entity.StockMovement;
import java.time.LocalDate;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Only inserts and organization-scoped reads; the ledger is append-only. */
public interface StockMovementRepository extends Repository<StockMovement, UUID> {

    StockMovement save(StockMovement movement);

    void flush();

    /** Each filter is left out when null; the posting dates are inclusive. */
    @Query("""
            select m from StockMovement m
            where m.organizationId = :organizationId
              and (:productId is null or m.productId = :productId)
              and (:warehouseId is null or m.warehouseId = :warehouseId)
              and (:documentId is null or m.documentId = :documentId)
              and (cast(:from as LocalDate) is null or m.postingDate >= :from)
              and (cast(:to as LocalDate) is null or m.postingDate <= :to)""")
    Page<StockMovement> search(
            @Param("organizationId") UUID organizationId,
            @Param("productId") UUID productId,
            @Param("warehouseId") UUID warehouseId,
            @Param("documentId") UUID documentId,
            @Param("from") LocalDate from,
            @Param("to") LocalDate to,
            Pageable pageable);
}
