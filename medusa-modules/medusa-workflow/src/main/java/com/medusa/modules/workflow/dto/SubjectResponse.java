package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.api.FactDefinition;
import java.util.List;

/** A kind of record that can be approved, with the facts a flow may look at. */
public record SubjectResponse(String key, String name, String moduleId, List<FactDefinition> facts) {
}
