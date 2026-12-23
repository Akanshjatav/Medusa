package com.medusa.modules.quality.repository;

import com.medusa.modules.quality.entity.RecallStock;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Always read through its recall, which names the organization. */
public interface RecallStockRepository extends Repository<RecallStock, RecallStock.Key> {

    List<RecallStock> saveAllAndFlush(Iterable<RecallStock> stock);

    List<RecallStock> findByRecallIdOrderByWarehouseId(UUID recallId);
}
