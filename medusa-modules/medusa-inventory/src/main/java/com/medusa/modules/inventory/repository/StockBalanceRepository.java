package com.medusa.modules.inventory.repository;

import com.medusa.modules.inventory.entity.StockBalance;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Read-only; posting changes balances through SQL. Sort by {@code p.code} for product code. */
public interface StockBalanceRepository extends Repository<StockBalance, UUID> {

    /** Each filter is left out when null. Products are joined so a list can be ordered by code. */
    @Query(value = """
            select b from StockBalance b join Product p on p.id = b.productId
            where b.organizationId = :organizationId
              and (:productId is null or b.productId = :productId)
              and (:warehouseId is null or b.warehouseId = :warehouseId)
              and (:includeZero = true or b.onHand <> 0)""",
            countQuery = """
            select count(b) from StockBalance b
            where b.organizationId = :organizationId
              and (:productId is null or b.productId = :productId)
              and (:warehouseId is null or b.warehouseId = :warehouseId)
              and (:includeZero = true or b.onHand <> 0)""")
    Page<StockBalance> search(
            @Param("organizationId") UUID organizationId,
            @Param("productId") UUID productId,
            @Param("warehouseId") UUID warehouseId,
            @Param("includeZero") boolean includeZero,
            Pageable pageable);
}
