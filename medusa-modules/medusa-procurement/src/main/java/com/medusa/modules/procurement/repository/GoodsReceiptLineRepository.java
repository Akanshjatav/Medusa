package com.medusa.modules.procurement.repository;

import com.medusa.modules.procurement.entity.GoodsReceiptLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface GoodsReceiptLineRepository extends Repository<GoodsReceiptLine, UUID> {

    List<GoodsReceiptLine> saveAll(Iterable<GoodsReceiptLine> lines);

    List<GoodsReceiptLine> findByGoodsReceiptIdOrderByLineNumber(UUID goodsReceiptId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from GoodsReceiptLine l where l.goodsReceiptId = :goodsReceiptId")
    void deleteByGoodsReceiptId(@Param("goodsReceiptId") UUID goodsReceiptId);
}
