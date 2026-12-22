package com.medusa.modules.procurement.repository;

import com.medusa.modules.procurement.domain.RequisitionStatus;
import com.medusa.modules.procurement.entity.Requisition;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface RequisitionRepository extends Repository<Requisition, UUID> {

    Requisition saveAndFlush(Requisition requisition);

    Optional<Requisition> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Locks the requisition until the transaction ends, so two requests cannot change it together. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Requisition r where r.id = :id and r.organizationId = :organizationId")
    Optional<Requisition> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select r from Requisition r
            where r.organizationId = :organizationId
              and (:status is null or r.status = :status)
              and (:warehouseId is null or r.warehouseId = :warehouseId)
              and lower(r.number) like :pattern escape '\\'""")
    Page<Requisition> search(
            @Param("organizationId") UUID organizationId,
            @Param("status") RequisitionStatus status,
            @Param("warehouseId") UUID warehouseId,
            @Param("pattern") String pattern,
            Pageable pageable);
}
