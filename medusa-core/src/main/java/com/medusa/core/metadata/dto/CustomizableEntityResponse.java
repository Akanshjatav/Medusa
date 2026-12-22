package com.medusa.core.metadata.dto;

import java.util.List;

/** @param systemFields names no custom field may use, sorted */
public record CustomizableEntityResponse(String key, String label, String moduleId, List<String> systemFields) {
}
