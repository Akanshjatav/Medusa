package com.medusa.modules.rules.dto;

/** @param matches whether the rule's condition holds for the facts tried */
public record TryResponse(boolean matches) {
}
