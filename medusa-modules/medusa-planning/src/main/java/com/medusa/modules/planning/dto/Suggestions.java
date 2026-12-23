package com.medusa.modules.planning.dto;

import java.time.LocalDate;
import java.util.List;

/** @param today the organization's date the suggestions were made for */
public record Suggestions(WarehouseReference warehouse, LocalDate today, int plans, List<Suggestion> items) {
}
