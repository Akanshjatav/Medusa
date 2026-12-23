package com.medusa.modules.sales.repository;

import com.medusa.modules.sales.entity.SalesOrderLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface SalesOrderLineRepository extends Repository<SalesOrderLine, UUID> {

    List<SalesOrderLine> saveAllAndFlush(Iterable<SalesOrderLine> lines);

    List<SalesOrderLine> findBySalesOrderIdOrderByLineNumber(UUID salesOrderId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from SalesOrderLine l where l.salesOrderId = :salesOrderId")
    void deleteBySalesOrderId(@Param("salesOrderId") UUID salesOrderId);
}
