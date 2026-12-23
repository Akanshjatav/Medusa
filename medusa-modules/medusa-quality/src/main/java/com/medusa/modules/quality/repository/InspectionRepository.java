package com.medusa.modules.quality.repository;

import com.medusa.modules.quality.domain.InspectionStatus;
import com.medusa.modules.quality.entity.Inspection;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization, so none can return another one's inspections. */
public interface InspectionRepository extends Repository<Inspection, UUID> {

    Inspection saveAndFlush(Inspection inspection);

    Optional<Inspection> findByIdAndOrganizationId(UUID id, UUID organizationId);

    Optional<Inspection> findByOrganizationIdAndSourceAndSourceId(UUID organizationId, String source, UUID sourceId);

    /** Locks the inspection until the transaction ends, so two decisions on it wait for each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from Inspection i where i.id = :id and i.organizationId = :organizationId")
    Optional<Inspection> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select i from Inspection i
            where i.organizationId = :organizationId
              and (:status is null or i.status = :status)
              and (:warehouseId is null or i.warehouseId = :warehouseId)
              and (lower(i.number) like :pattern escape '\\'
                   or lower(i.sourceReference) like :pattern escape '\\')""")
    Page<Inspection> search(
            @Param("organizationId") UUID organizationId,
            @Param("status") InspectionStatus status,
            @Param("warehouseId") UUID warehouseId,
            @Param("pattern") String pattern,
            Pageable pageable);
}
