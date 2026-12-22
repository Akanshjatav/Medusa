package com.medusa.modules.supplier.repository;

import com.medusa.modules.supplier.entity.SupplierCategory;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization. */
public interface SupplierCategoryRepository extends Repository<SupplierCategory, UUID> {

    SupplierCategory saveAndFlush(SupplierCategory category);

    Optional<SupplierCategory> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<SupplierCategory> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    boolean existsByOrganizationIdAndCode(UUID organizationId, String code);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select c from SupplierCategory c
            where c.organizationId = :organizationId
              and (lower(c.code) like :pattern escape '\\' or lower(c.name) like :pattern escape '\\')""")
    Page<SupplierCategory> search(
            @Param("organizationId") UUID organizationId, @Param("pattern") String pattern, Pageable pageable);
}
