package com.medusa.modules.sample.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.sample.SampleModule;
import com.medusa.modules.sample.dto.CreateRecordRequest;
import com.medusa.modules.sample.dto.RecordPageResponse;
import com.medusa.modules.sample.dto.RecordResponse;
import com.medusa.modules.sample.service.SampleRecordService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sample/records")
@RequiresActiveModule(SampleModule.ID)
public class SampleRecordController {

    private final SampleRecordService service;

    SampleRecordController(SampleRecordService service) {
        this.service = service;
    }

    /** The setting {@code sample.records.pageSize} decides how many records a page has. */
    @GetMapping
    public RecordPageResponse list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(defaultValue = "createdAt") @Pattern(regexp = "name|createdAt") String sort,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        return service.list(user, page, search, Sort.by(Sort.Direction.fromString(direction), sort, "id"));
    }

    @GetMapping("/{id}")
    public RecordResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return service.get(user, id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RecordResponse create(
            @AuthenticationPrincipal AuthenticatedUser user, @Valid @RequestBody CreateRecordRequest request) {
        return service.create(user, request);
    }
}
