package com.medusa.modules.sales.repository;

import com.medusa.modules.sales.domain.DispatchStatus;
import com.medusa.modules.sales.entity.Dispatch;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization, so none can return another one's dispatches. */
public interface DispatchRepository extends Repository<Dispatch, UUID> {

    Dispatch saveAndFlush(Dispatch dispatch);

    List<Dispatch> saveAllAndFlush(Iterable<Dispatch> dispatches);

    Optional<Dispatch> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<Dispatch> findBySalesOrderIdAndStatusOrderByNumber(UUID salesOrderId, DispatchStatus status);

    List<Dispatch> findBySalesOrderIdOrderByNumber(UUID salesOrderId);

    /** Locks the dispatch until the transaction ends, so it cannot be posted twice at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from Dispatch d where d.id = :id and d.organizationId = :organizationId")
    Optional<Dispatch> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select d from Dispatch d
            where d.organizationId = :organizationId
              and (:status is null or d.status = :status)
              and (:salesOrderId is null or d.salesOrderId = :salesOrderId)
              and (lower(d.number) like :pattern escape '\\'
                   or lower(coalesce(d.carrierReference, '')) like :pattern escape '\\')""")
    Page<Dispatch> search(
            @Param("organizationId") UUID organizationId,
            @Param("status") DispatchStatus status,
            @Param("salesOrderId") UUID salesOrderId,
            @Param("pattern") String pattern,
            Pageable pageable);
}
