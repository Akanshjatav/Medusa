package com.medusa.core.webhooks.controller;

import com.medusa.core.security.CurrentUser;
import com.medusa.core.webhooks.dto.WebhookDeliveryResponse;
import com.medusa.core.webhooks.dto.WebhookEventResponse;
import com.medusa.core.webhooks.dto.WebhookRequest;
import com.medusa.core.webhooks.dto.WebhookResponse;
import com.medusa.core.webhooks.service.WebhookService;
import jakarta.validation.Valid;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/platform/webhooks")
class WebhookController {

    private final WebhookService service;

    WebhookController(WebhookService service) {
        this.service = service;
    }

    @GetMapping("/events")
    List<WebhookEventResponse> events() {
        return service.eventTypes();
    }

    @GetMapping
    List<WebhookResponse> list(@AuthenticationPrincipal CurrentUser caller) {
        return service.list(caller);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    WebhookResponse create(@AuthenticationPrincipal CurrentUser caller, @Valid @RequestBody WebhookRequest request) {
        return service.create(caller, request);
    }

    @GetMapping("/{id}")
    WebhookResponse get(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        return service.get(caller, id);
    }

    @PutMapping("/{id}")
    WebhookResponse update(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id,
            @Valid @RequestBody WebhookRequest request) {
        return service.update(caller, id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        service.delete(caller, id);
    }

    @PostMapping("/{id}/secret")
    WebhookResponse newSecret(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        return service.newSecret(caller, id);
    }

    @GetMapping("/{id}/deliveries")
    List<WebhookDeliveryResponse> deliveries(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id) {
        return service.deliveries(caller, id);
    }

    @PostMapping("/{id}/deliveries/{deliveryId}/retry")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void retry(@AuthenticationPrincipal CurrentUser caller, @PathVariable UUID id, @PathVariable UUID deliveryId) {
        service.retry(caller, id, deliveryId);
    }
}
