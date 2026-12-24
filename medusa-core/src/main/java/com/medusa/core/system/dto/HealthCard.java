package com.medusa.core.system.dto;

/**
 * One part of the system on the System health page.
 *
 * @param status GREEN, AMBER (needs a look, the system still works) or RED (something is broken)
 * @param link where to look next in the application, or null
 */
public record HealthCard(String key, String name, String status, String summary, String detail, String link) {
}
