package com.medusa.core.transfer.dto;

/**
 * One thing an import would do.
 *
 * @param kind SETTING, CUSTOM_FIELD, SAVED_VIEW or PACKAGE
 * @param action CREATE, UPDATE, UNCHANGED or BLOCKED
 * @param detail what changes, or why it cannot be imported; may be null
 */
public record TransferItem(String kind, String name, String action, String detail) {
}
