package com.medusa.core.transfer;

import com.medusa.core.security.CurrentUser;
import com.medusa.core.transfer.dto.TransferPlan;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Moving configuration between installations. The package is sent as the request body, exactly
 * as it was exported.
 */
@RestController
@RequestMapping("/api/v1/platform/configuration-transfer")
class ConfigurationTransferController {

    private final ConfigurationTransferService service;

    ConfigurationTransferController(ConfigurationTransferService service) {
        this.service = service;
    }

    @GetMapping("/export")
    ResponseEntity<String> export(@AuthenticationPrincipal CurrentUser caller) {
        ConfigurationTransferService.Export export = service.export(caller);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(export.fileName()).build().toString())
                .body(export.content());
    }

    @PostMapping(path = "/preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    TransferPlan preview(@AuthenticationPrincipal CurrentUser caller, @RequestBody String file) {
        return service.preview(caller, file);
    }

    /** 200 when it was applied; 422 with the plan when something is blocked and nothing changed. */
    @PostMapping(path = "/import", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TransferPlan> apply(@AuthenticationPrincipal CurrentUser caller, @RequestBody String file) {
        TransferPlan plan = service.apply(caller, file);
        return ResponseEntity.status(plan.applied() ? HttpStatus.OK : HttpStatus.UNPROCESSABLE_CONTENT).body(plan);
    }
}
