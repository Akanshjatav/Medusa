package com.medusa.modules.inventory.repository;

import com.medusa.modules.inventory.domain.StockDocumentStatus;
import com.medusa.modules.inventory.domain.StockDocumentType;
import com.medusa.modules.inventory.entity.StockDocument;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization. */
public interface StockDocumentRepository extends Repository<StockDocument, UUID> {

    StockDocument saveAndFlush(StockDocument document);

    Optional<StockDocument> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Only the type, so the document itself is first read when it is locked. */
    @Query("select d.type from StockDocument d where d.id = :id and d.organizationId = :organizationId")
    Optional<StockDocumentType> findType(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /** The reversals of a document, oldest first. */
    List<StockDocument> findByReversesIdAndOrganizationIdOrderByPostedAtAscIdAsc(UUID reversesId, UUID organizationId);

    List<StockDocument> findByOrganizationIdAndReversesIdIn(UUID organizationId, Collection<UUID> reversesIds);

    /** Locks the document until the transaction ends, so two requests cannot post or reverse it together. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from StockDocument d where d.id = :id and d.organizationId = :organizationId")
    Optional<StockDocument> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /** Each filter is left out when null. */
    @Query("""
            select d from StockDocument d
            where d.organizationId = :organizationId
              and (:status is null or d.status = :status)
              and (:type is null or d.type = :type)
              and (:warehouseId is null or d.warehouseId = :warehouseId)""")
    Page<StockDocument> search(
            @Param("organizationId") UUID organizationId,
            @Param("status") StockDocumentStatus status,
            @Param("type") StockDocumentType type,
            @Param("warehouseId") UUID warehouseId,
            Pageable pageable);
}
