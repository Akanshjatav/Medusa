package com.medusa.modules.planning.repository;

import com.medusa.modules.planning.entity.StockPlan;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Offers only queries that name an organization. */
public interface StockPlanRepository extends Repository<StockPlan, StockPlan.Key> {

    StockPlan saveAndFlush(StockPlan plan);

    void delete(StockPlan plan);

    Optional<StockPlan> findByOrganizationIdAndWarehouseIdAndProductId(UUID organizationId, UUID warehouseId,
            UUID productId);

    List<StockPlan> findByOrganizationIdAndWarehouseId(UUID organizationId, UUID warehouseId);

    @Query("""
            select p from StockPlan p
            where p.organizationId = :organizationId
              and (:warehouseId is null or p.warehouseId = :warehouseId)
              and (:productId is null or p.productId = :productId)""")
    Page<StockPlan> search(@Param("organizationId") UUID organizationId, @Param("warehouseId") UUID warehouseId,
            @Param("productId") UUID productId, Pageable pageable);
}
