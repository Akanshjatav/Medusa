package com.medusa.modules.sample.repository;

import com.medusa.modules.sample.entity.SampleRecord;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.repository.Repository;

/** Offers only queries that name an organization, so none can return another one's records. */
public interface SampleRecordRepository extends Repository<SampleRecord, UUID> {

    /** Writes at once, so that the returned record has its creation time. */
    SampleRecord saveAndFlush(SampleRecord sampleRecord);

    Page<SampleRecord> findByOrganizationIdAndNameContainingIgnoreCase(
            UUID organizationId, String name, Pageable pageable);

    Optional<SampleRecord> findByIdAndOrganizationId(UUID id, UUID organizationId);
}
