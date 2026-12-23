package com.medusa.modules.workflow.dto;

import com.medusa.modules.workflow.domain.StepState;
import com.medusa.modules.workflow.flow.Approval;
import com.medusa.modules.workflow.flow.Condition;
import java.util.List;

public record StepItem(int index, String key, String name, Approval approval, Condition condition, StepState state,
        List<TaskItem> tasks) {
}
