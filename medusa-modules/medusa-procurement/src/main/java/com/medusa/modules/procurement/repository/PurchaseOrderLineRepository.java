package com.medusa.modules.procurement.repository;

import com.medusa.modules.procurement.entity.PurchaseOrderLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface PurchaseOrderLineRepository extends Repository<PurchaseOrderLine, UUID> {

    List<PurchaseOrderLine> saveAll(Iterable<PurchaseOrderLine> lines);

    List<PurchaseOrderLine> findByPurchaseOrderIdOrderByLineNumber(UUID purchaseOrderId);

    List<PurchaseOrderLine> saveAllAndFlush(Iterable<PurchaseOrderLine> lines);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from PurchaseOrderLine l where l.purchaseOrderId = :purchaseOrderId")
    void deleteByPurchaseOrderId(@Param("purchaseOrderId") UUID purchaseOrderId);
}
