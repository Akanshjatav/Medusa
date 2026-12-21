package com.medusa.modules.inventory.repository;

import java.math.BigDecimal;
import java.util.UUID;

/** A sum of base quantities for one document or line. */
public interface QuantityById {

    UUID getId();

    BigDecimal getQuantity();
}
