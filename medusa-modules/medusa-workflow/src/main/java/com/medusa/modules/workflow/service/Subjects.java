package com.medusa.modules.workflow.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.modules.workflow.api.FactDefinition;
import com.medusa.modules.workflow.api.WorkflowSubject;
import com.medusa.modules.workflow.api.WorkflowSubjects;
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

/**
 * The kinds of records that modules offer for approval. A kind is offered only while its module is
 * active; flows for it stay, and work again when the module is switched back on.
 */
@Component
public class Subjects {

    private static final Pattern KEY = Pattern.compile("[a-z0-9-]+(\\.[a-z0-9-]+)+");
    private static final Pattern FACT = Pattern.compile("[a-z][a-zA-Z0-9]{0,39}");

    private final Map<String, WorkflowSubject> known = new LinkedHashMap<>();
    private final ModuleStatus modules;

    Subjects(ObjectProvider<WorkflowSubjects> sources, ModuleStatus modules) {
        this.modules = modules;
        sources.orderedStream().flatMap(source -> source.workflowSubjects().stream()).forEach(subject -> {
            if (subject.key() == null || !KEY.matcher(subject.key()).matches() || subject.moduleId() == null
                    || subject.name() == null || subject.facts() == null) {
                throw new IllegalStateException("A workflow subject needs a dotted lowercase key, a module and a name: "
                        + subject.key());
            }
            Set<String> facts = new HashSet<>();
            for (FactDefinition fact : subject.facts()) {
                if (fact.key() == null || !FACT.matcher(fact.key()).matches() || fact.type() == null
                        || !facts.add(fact.key())) {
                    throw new IllegalStateException("Workflow subject " + subject.key() + " has a bad fact: " + fact.key());
                }
            }
            if (known.putIfAbsent(subject.key(), subject) != null) {
                throw new IllegalStateException("Two modules offer the workflow subject " + subject.key());
            }
        });
    }

    /** The kind of record, while its module is active. */
    public Optional<WorkflowSubject> find(String key) {
        return Optional.ofNullable(key == null ? null : known.get(key))
                .filter(subject -> modules.isActive(subject.moduleId()));
    }

    /** The kind of record whatever its module's state, to name it in lists. */
    public Optional<WorkflowSubject> describe(String key) {
        return Optional.ofNullable(key == null ? null : known.get(key));
    }

    public List<WorkflowSubject> available() {
        return known.values().stream().filter(subject -> modules.isActive(subject.moduleId()))
                .sorted(Comparator.comparing(WorkflowSubject::name)).toList();
    }
}
