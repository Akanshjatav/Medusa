package com.medusa.modules.procurement.repository;

import com.medusa.modules.procurement.domain.PurchaseOrderStatus;
import com.medusa.modules.procurement.entity.PurchaseOrder;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderRepository extends Repository<PurchaseOrder, UUID> {

    PurchaseOrder saveAndFlush(PurchaseOrder order);

    Optional<PurchaseOrder> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Locks the order until the transaction ends, so two requests cannot change it together. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from PurchaseOrder o where o.id = :id and o.organizationId = :organizationId")
    Optional<PurchaseOrder> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select o from PurchaseOrder o
            where o.organizationId = :organizationId
              and (:status is null or o.status = :status)
              and (:supplierId is null or o.supplierId = :supplierId)
              and (:warehouseId is null or o.warehouseId = :warehouseId)
              and (lower(o.number) like :pattern escape '\\'
                   or lower(coalesce(o.supplierReference, '')) like :pattern escape '\\')""")
    Page<PurchaseOrder> search(
            @Param("organizationId") UUID organizationId,
            @Param("status") PurchaseOrderStatus status,
            @Param("supplierId") UUID supplierId,
            @Param("warehouseId") UUID warehouseId,
            @Param("pattern") String pattern,
            Pageable pageable);
}
