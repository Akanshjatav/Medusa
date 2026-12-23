package com.medusa.modules.quality.repository;

import com.medusa.modules.quality.domain.RecallStatus;
import com.medusa.modules.quality.entity.Recall;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization. */
public interface RecallRepository extends Repository<Recall, UUID> {

    Recall saveAndFlush(Recall recall);

    Optional<Recall> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Locks the recall until the transaction ends, so it cannot be closed twice at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from Recall r where r.id = :id and r.organizationId = :organizationId")
    Optional<Recall> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    @Query("""
            select r from Recall r
            where r.organizationId = :organizationId
              and (:status is null or r.status = :status)
              and (:productId is null or r.productId = :productId)""")
    Page<Recall> search(@Param("organizationId") UUID organizationId, @Param("status") RecallStatus status,
            @Param("productId") UUID productId, Pageable pageable);
}
