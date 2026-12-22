package com.medusa.modules.procurement.repository;

import com.medusa.modules.procurement.entity.RequisitionLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface RequisitionLineRepository extends Repository<RequisitionLine, UUID> {

    List<RequisitionLine> saveAll(Iterable<RequisitionLine> lines);

    List<RequisitionLine> findByRequisitionIdOrderByLineNumber(UUID requisitionId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from RequisitionLine l where l.requisitionId = :requisitionId")
    void deleteByRequisitionId(@Param("requisitionId") UUID requisitionId);
}
