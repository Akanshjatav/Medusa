package com.medusa.modules.sample.dto;

import com.medusa.modules.sample.entity.SampleRecord;
import java.util.List;
import org.springframework.data.domain.Page;

/** One page of records, newest first. Page numbers start at 0. */
public record RecordPageResponse(List<RecordResponse> items, int page, int size, long totalItems) {

    public static RecordPageResponse from(Page<SampleRecord> source) {
        return new RecordPageResponse(
                source.map(RecordResponse::from).getContent(),
                source.getNumber(),
                source.getSize(),
                source.getTotalElements());
    }
}
