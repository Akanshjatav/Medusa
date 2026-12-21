package com.medusa.modules.inventory.repository;

import com.medusa.modules.inventory.entity.UnitOfMeasure;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization, so none can return another one's units. */
public interface UnitOfMeasureRepository extends Repository<UnitOfMeasure, UUID> {

    UnitOfMeasure saveAndFlush(UnitOfMeasure unit);

    Optional<UnitOfMeasure> findByIdAndOrganizationId(UUID id, UUID organizationId);

    List<UnitOfMeasure> findByOrganizationIdAndIdIn(UUID organizationId, Collection<UUID> ids);

    boolean existsByOrganizationIdAndCode(UUID organizationId, String code);

    /** @param pattern lower case, with {@code \}, {@code %} and {@code _} escaped */
    @Query("""
            select u from UnitOfMeasure u
            where u.organizationId = :organizationId
              and (lower(u.code) like :pattern escape '\\' or lower(u.name) like :pattern escape '\\')""")
    Page<UnitOfMeasure> search(
            @Param("organizationId") UUID organizationId, @Param("pattern") String pattern, Pageable pageable);
}
