package com.medusa.modules.sample.service;

import com.medusa.contracts.module.ConfigurationReader;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.sample.SampleModule;
import com.medusa.modules.sample.dto.CreateRecordRequest;
import com.medusa.modules.sample.dto.RecordPageResponse;
import com.medusa.modules.sample.dto.RecordResponse;
import com.medusa.modules.sample.entity.SampleRecord;
import com.medusa.modules.sample.repository.SampleRecordRepository;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Works only with the records of the caller's own organization. */
@Service
public class SampleRecordService {

    private final SampleRecordRepository records;
    private final ConfigurationReader configuration;

    SampleRecordService(SampleRecordRepository records, ConfigurationReader configuration) {
        this.records = records;
        this.configuration = configuration;
    }

    @PreAuthorize("hasAuthority('" + SampleModule.RECORD_READ + "')")
    @Transactional(readOnly = true)
    public RecordPageResponse list(AuthenticatedUser caller, int page, String search, Sort sort) {
        int size = (int) configuration.getLong(SampleModule.RECORDS_PAGE_SIZE, caller.organizationId());
        return RecordPageResponse.from(records.findByOrganizationIdAndNameContainingIgnoreCase(
                caller.organizationId(), search.strip(), PageRequest.of(page, size, sort)));
    }

    /** A record of another organization gives the same answer as one that does not exist. */
    @PreAuthorize("hasAuthority('" + SampleModule.RECORD_READ + "')")
    @Transactional(readOnly = true)
    public RecordResponse get(AuthenticatedUser caller, UUID id) {
        return records.findByIdAndOrganizationId(id, caller.organizationId())
                .map(RecordResponse::from)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "There is no such record."));
    }

    @PreAuthorize("hasAuthority('" + SampleModule.RECORD_CREATE + "')")
    @Transactional
    public RecordResponse create(AuthenticatedUser caller, CreateRecordRequest request) {
        if (!configuration.getBoolean(SampleModule.RECORDS_ENABLED, caller.organizationId())) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT, "New records are turned off in the settings of this module.");
        }
        String description = request.description() == null || request.description().isBlank()
                ? null : request.description().strip();
        return RecordResponse.from(records.saveAndFlush(new SampleRecord(
                caller.organizationId(), caller.id(), request.name().strip(), description)));
    }
}
