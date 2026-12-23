package com.medusa.modules.sales.repository;

import com.medusa.modules.sales.domain.SalesOrderStatus;
import com.medusa.modules.sales.entity.SalesOrder;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization, so none can return another one's orders. */
public interface SalesOrderRepository extends Repository<SalesOrder, UUID> {

    SalesOrder saveAndFlush(SalesOrder order);

    Optional<SalesOrder> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Locks the order until the transaction ends, so two requests cannot change it together. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from SalesOrder o where o.id = :id and o.organizationId = :organizationId")
    Optional<SalesOrder> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select o from SalesOrder o
            where o.organizationId = :organizationId
              and (:status is null or o.status = :status)
              and (:customerId is null or o.customerId = :customerId)
              and (:warehouseId is null or o.warehouseId = :warehouseId)
              and (lower(o.number) like :pattern escape '\\'
                   or lower(coalesce(o.customerReference, '')) like :pattern escape '\\')""")
    Page<SalesOrder> search(
            @Param("organizationId") UUID organizationId,
            @Param("status") SalesOrderStatus status,
            @Param("customerId") UUID customerId,
            @Param("warehouseId") UUID warehouseId,
            @Param("pattern") String pattern,
            Pageable pageable);
}
