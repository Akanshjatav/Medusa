package com.medusa.modules.workflow.dto;

import jakarta.validation.constraints.NotNull;

/** @param revision the draft's revision the publisher saw; publishing is refused if it changed since */
public record PublishRequest(@NotNull Integer revision) {
}
