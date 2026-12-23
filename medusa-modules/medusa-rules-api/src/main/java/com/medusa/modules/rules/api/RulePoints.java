package com.medusa.modules.rules.api;

import java.util.List;

/** Implemented by a module, as a bean, to name the points where it checks rules. */
public interface RulePoints {

    List<RulePoint> rulePoints();
}
