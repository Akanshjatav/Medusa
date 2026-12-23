package com.medusa.modules.rules.controller;

import com.medusa.contracts.module.RequiresActiveModule;
import com.medusa.contracts.security.AuthenticatedUser;
import com.medusa.modules.rules.RulesModule;
import com.medusa.modules.rules.dto.PageResponse;
import com.medusa.modules.rules.dto.PointResponse;
import com.medusa.modules.rules.dto.RuleHistoryItem;
import com.medusa.modules.rules.dto.RuleRequest;
import com.medusa.modules.rules.dto.RuleResponse;
import com.medusa.modules.rules.dto.RuleUpdate;
import com.medusa.modules.rules.dto.TryRequest;
import com.medusa.modules.rules.dto.TryResponse;
import com.medusa.modules.rules.service.RuleService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/rules")
@RequiresActiveModule(RulesModule.ID)
public class RuleController {

    private final RuleService rules;

    RuleController(RuleService rules) {
        this.rules = rules;
    }

    /** Where rules can be made, with the facts and actions of each point. */
    @GetMapping("/points")
    public List<PointResponse> points() {
        return rules.points();
    }

    @GetMapping
    public PageResponse<RuleResponse> list(@AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam(required = false) String point, @RequestParam(required = false) Boolean active) {
        return rules.list(user, page, size, point, active);
    }

    @GetMapping("/{id}")
    public RuleResponse get(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return rules.get(user, id);
    }

    @GetMapping("/{id}/history")
    public List<RuleHistoryItem> history(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return rules.history(user, id);
    }

    /** Whether the rule's condition holds for some facts. Changes nothing. */
    @PostMapping("/{id}/try")
    public TryResponse tryWith(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody TryRequest request) {
        return rules.tryWith(user, id, request.facts());
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public RuleResponse create(@AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody RuleRequest request) {
        return rules.create(user, request);
    }

    /** Only a switched-off rule. */
    @PutMapping("/{id}")
    public RuleResponse update(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id,
            @Valid @RequestBody RuleUpdate request) {
        return rules.update(user, id, request);
    }

    @PostMapping("/{id}/activate")
    public RuleResponse activate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return rules.activate(user, id);
    }

    @PostMapping("/{id}/deactivate")
    public RuleResponse deactivate(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        return rules.deactivate(user, id);
    }

    /** Only a switched-off rule. */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@AuthenticationPrincipal AuthenticatedUser user, @PathVariable UUID id) {
        rules.delete(user, id);
    }
}
