package com.medusa.modules.rules.repository;

import com.medusa.modules.rules.entity.RuleHistoryEntry;
import java.util.List;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Adds and reads; nothing else. */
public interface RuleHistoryRepository extends Repository<RuleHistoryEntry, UUID> {

    RuleHistoryEntry saveAndFlush(RuleHistoryEntry entry);

    List<RuleHistoryEntry> findByOrganizationIdAndRuleIdOrderByCreatedAtAscIdAsc(UUID organizationId, UUID ruleId);
}
