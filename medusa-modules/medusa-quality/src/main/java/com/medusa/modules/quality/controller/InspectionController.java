package com.medusa.modules.quality.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.quality.QualityModule;
import com.medusa.modules.quality.domain.InspectionStatus;
import com.medusa.modules.quality.dto.DecisionRequest;
import com.medusa.modules.quality.dto.InspectionListItem;
import com.medusa.modules.quality.dto.InspectionResponse;
import com.medusa.modules.quality.dto.PageResponse;
import com.medusa.modules.quality.service.InspectionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/quality")
@RequiresActiveModule(QualityModule.ID)
public class InspectionController {

    private final InspectionService inspections;

    InspectionController(InspectionService inspections) {
        this.inspections = inspections;
    }

    /** Searches the number and the source's number. Newest first unless sorted otherwise. */
    @GetMapping("/inspections")
    public PageResponse<InspectionListItem> list(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(defaultValue = "") @Size(max = 100) String search,
            @RequestParam(required = false) InspectionStatus status,
            @RequestParam(required = false) UUID warehouseId,
            @RequestParam(defaultValue = "createdAt") @Pattern(regexp = "number|status|createdAt|updatedAt") String sort,
            @RequestParam(defaultValue = "desc") @Pattern(regexp = "asc|desc") String direction) {
        return inspections.list(user, page, size, search, status, warehouseId,
                Sort.by(Sort.Direction.fromString(direction), sort).and(Sort.by(Sort.Direction.DESC, "number")));
    }

    @GetMapping("/inspections/{id}")
    public InspectionResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return inspections.get(user, id);
    }

    /**
     * Releases, blocks or scraps inspected goods. Needs an {@code Idempotency-Key} header, new for each
     * decision; sent again with the same key, it decides nothing and returns the inspection.
     */
    @PostMapping("/inspections/{id}/decisions")
    public InspectionResponse decide(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @RequestHeader("Idempotency-Key") String key, @Valid @RequestBody DecisionRequest request) {
        return inspections.decide(user, id, key, request);
    }
}
