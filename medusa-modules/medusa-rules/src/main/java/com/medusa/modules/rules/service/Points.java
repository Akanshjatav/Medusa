package com.medusa.modules.rules.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.modules.rules.api.RuleFact;
import com.medusa.modules.rules.api.RulePoint;
import com.medusa.modules.rules.api.RulePoints;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** The points where modules check rules. A point counts only while its module is active. */
@Component
public class Points {

    private static final Pattern KEY = Pattern.compile("[a-z0-9-]+(\\.[a-z0-9-]+)+");
    private static final Pattern FACT = Pattern.compile("[a-z][a-zA-Z0-9]{0,39}");

    private final Map<String, RulePoint> known = new LinkedHashMap<>();
    private final ModuleStatus modules;

    Points(ObjectProvider<RulePoints> sources, ModuleStatus modules) {
        this.modules = modules;
        sources.orderedStream().flatMap(source -> source.rulePoints().stream()).forEach(point -> {
            if (point.key() == null || !KEY.matcher(point.key()).matches() || point.moduleId() == null
                    || point.name() == null || point.facts() == null || point.actions() == null
                    || point.actions().isEmpty()) {
                throw new IllegalStateException("A rule point needs a dotted lowercase key, a module, a name and actions: "
                        + point.key());
            }
            Set<String> facts = new HashSet<>();
            for (RuleFact fact : point.facts()) {
                if (fact.key() == null || !FACT.matcher(fact.key()).matches() || fact.type() == null
                        || !facts.add(fact.key())) {
                    throw new IllegalStateException("Rule point " + point.key() + " has a bad fact: " + fact.key());
                }
            }
            if (known.putIfAbsent(point.key(), point) != null) {
                throw new IllegalStateException("Two modules offer the rule point " + point.key());
            }
        });
    }

    public Optional<RulePoint> find(String key) {
        return describe(key).filter(point -> modules.isActive(point.moduleId()));
    }

    public Optional<RulePoint> describe(String key) {
        return Optional.ofNullable(key == null ? null : known.get(key));
    }

    public List<RulePoint> available() {
        return known.values().stream().filter(point -> modules.isActive(point.moduleId()))
                .sorted(Comparator.comparing(RulePoint::key)).toList();
    }
}
