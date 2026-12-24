package com.medusa.core.events.controller;

import com.medusa.core.events.dto.EventDeliveryResponse;
import com.medusa.core.events.service.EventDeliveryService;
import com.medusa.core.security.CurrentUser;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/events/deliveries")
class EventDeliveryController {

    private final EventDeliveryService service;

    EventDeliveryController(EventDeliveryService service) {
        this.service = service;
    }

    @GetMapping
    List<EventDeliveryResponse> list(@AuthenticationPrincipal CurrentUser caller,
            @RequestParam(defaultValue = "STUCK") String status) {
        return service.list(caller, status);
    }

    @PostMapping("/{id}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void retry(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        service.retry(caller, id);
    }
}
