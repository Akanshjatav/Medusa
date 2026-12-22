package com.medusa.modules.sales.repository;

import com.medusa.modules.sales.entity.Customer;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

/** Offers only queries that name an organization, so none can return another one's customers. */
public interface CustomerRepository extends Repository<Customer, UUID> {

    Customer saveAndFlush(Customer customer);

    Optional<Customer> findByIdAndOrganizationId(UUID id, UUID organizationId);

    /** Locked until the transaction ends, so two changes of one customer cannot mix. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from Customer c where c.id = :id and c.organizationId = :organizationId")
    Optional<Customer> lockByIdAndOrganizationId(@Param("id") UUID id, @Param("organizationId") UUID organizationId);

    boolean existsByOrganizationIdAndCode(UUID organizationId, String code);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select c from Customer c
            where c.organizationId = :organizationId
              and (:active is null or c.active = :active)
              and (lower(c.code) like :pattern escape '\\' or lower(c.name) like :pattern escape '\\'
                   or lower(coalesce(c.email, '')) like :pattern escape '\\')""")
    Page<Customer> search(
            @Param("organizationId") UUID organizationId,
            @Param("active") Boolean active,
            @Param("pattern") String pattern,
            Pageable pageable);
}
