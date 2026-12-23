package com.medusa.modules.sales.dto;

import java.util.UUID;

public record CustomerReference(UUID id, String code, String name, boolean active) {
}
