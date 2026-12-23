package com.medusa.modules.quality.repository;

import com.medusa.modules.quality.entity.InspectionDecision;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Decisions are always read through their inspection, which names the organization. */
public interface InspectionDecisionRepository extends Repository<InspectionDecision, UUID> {

    List<InspectionDecision> saveAllAndFlush(Iterable<InspectionDecision> decisions);

    List<InspectionDecision> findByInspectionIdOrderByDecidedAtAscIdAsc(UUID inspectionId);
}
