package com.medusa.modules.sales.repository;

import com.medusa.modules.sales.domain.ReturnStatus;
import com.medusa.modules.sales.entity.CustomerReturn;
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

/** Offers only queries that name an organization, so none can return another one's returns. */
public interface CustomerReturnRepository extends Repository<CustomerReturn, UUID> {

    CustomerReturn saveAndFlush(CustomerReturn customerReturn);

    List<CustomerReturn> saveAllAndFlush(Iterable<CustomerReturn> returns);

    Optional<CustomerReturn> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<CustomerReturn> findBySalesOrderIdAndStatusOrderByNumber(UUID salesOrderId, ReturnStatus status);

    List<CustomerReturn> findBySalesOrderIdOrderByNumber(UUID salesOrderId);

    /** Locks the return until the transaction ends, so it cannot be posted twice at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from CustomerReturn r where r.id = :id and r.organizationId = :organizationId")
    Optional<CustomerReturn> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select r from CustomerReturn r
            where r.organizationId = :organizationId
              and (:status is null or r.status = :status)
              and (:salesOrderId is null or r.salesOrderId = :salesOrderId)
              and (lower(r.number) like :pattern escape '\\'
                   or lower(coalesce(r.customerReference, '')) like :pattern escape '\\')""")
    Page<CustomerReturn> search(
            @Param("organizationId") UUID organizationId,
            @Param("status") ReturnStatus status,
            @Param("salesOrderId") UUID salesOrderId,
            @Param("pattern") String pattern,
            Pageable pageable);
}
