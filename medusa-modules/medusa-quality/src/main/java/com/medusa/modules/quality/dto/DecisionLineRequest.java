package com.medusa.modules.quality.dto;

import com.medusa.modules.quality.domain.DecisionAction;
import com.medusa.modules.quality.domain.Stage;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * Moves goods of one line out of a stage.
 *
 * @param from where the goods are now: waiting, or blocked
 * @param action release, block (only from waiting) or scrap
 * @param quantity in the product's base unit, at most what the stage has
 */
public record DecisionLineRequest(
        @NotNull UUID lineId,
        @NotNull Stage from,
        @NotNull DecisionAction action,
        @NotNull @Positive @Digits(integer = 15, fraction = 4) BigDecimal quantity) {
}
