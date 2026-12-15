package com.medusa.modules.sample.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateRecordRequest(
        @NotBlank @Size(max = 200) String name, @Size(max = 2000) String description) {
}
