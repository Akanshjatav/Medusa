package com.medusa.modules.quality.repository;

import com.medusa.modules.quality.entity.InspectionLine;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Lines are always read through their inspection, which names the organization. */
public interface InspectionLineRepository extends Repository<InspectionLine, UUID> {

    List<InspectionLine> saveAllAndFlush(Iterable<InspectionLine> lines);

    List<InspectionLine> findByInspectionIdOrderByLineNumber(UUID inspectionId);

    List<InspectionLine> findByInspectionIdInOrderByLineNumber(List<UUID> inspectionIds);
}
