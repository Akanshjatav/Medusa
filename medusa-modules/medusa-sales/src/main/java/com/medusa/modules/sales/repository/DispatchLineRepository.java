package com.medusa.modules.sales.repository;

import com.medusa.modules.sales.entity.DispatchLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface DispatchLineRepository extends Repository<DispatchLine, UUID> {

    List<DispatchLine> saveAllAndFlush(Iterable<DispatchLine> lines);

    List<DispatchLine> findByDispatchIdOrderByLineNumber(UUID dispatchId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from DispatchLine l where l.dispatchId = :dispatchId")
    void deleteByDispatchId(@Param("dispatchId") UUID dispatchId);
}
