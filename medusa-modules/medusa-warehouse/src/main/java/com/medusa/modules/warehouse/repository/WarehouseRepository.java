package com.medusa.modules.warehouse.repository;

import com.medusa.modules.warehouse.entity.Warehouse;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization, so none can return another one's warehouses. */
public interface WarehouseRepository extends Repository<Warehouse, UUID> {

    /** Writes at once, so that the returned warehouse has its timestamps. */
    Warehouse saveAndFlush(Warehouse warehouse);

    Optional<Warehouse> findByIdAndOrganizationId(UUID id, UUID organizationId);

    boolean existsByOrganizationIdAndCode(UUID organizationId, String code);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select w from Warehouse w
            where w.organizationId = :organizationId
              and (:active is null or w.active = :active)
              and (lower(w.code) like :pattern escape '\\' or lower(w.name) like :pattern escape '\\')""")
    Page<Warehouse> search(
            @Param("organizationId") UUID organizationId,
            @Param("active") Boolean active,
            @Param("pattern") String pattern,
            Pageable pageable);
}
