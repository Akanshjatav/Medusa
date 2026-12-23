package com.medusa.modules.sales.repository;

import com.medusa.modules.sales.entity.CustomerReturnLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface CustomerReturnLineRepository extends Repository<CustomerReturnLine, UUID> {

    List<CustomerReturnLine> saveAllAndFlush(Iterable<CustomerReturnLine> lines);

    List<CustomerReturnLine> findByReturnIdOrderByLineNumber(UUID returnId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from CustomerReturnLine l where l.returnId = :returnId")
    void deleteByReturnId(@Param("returnId") UUID returnId);
}
