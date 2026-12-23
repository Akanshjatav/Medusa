package com.medusa.modules.workflow.service;

import com.medusa.contracts.module.ModuleStatus;
import com.medusa.modules.workflow.WorkflowModule;
import com.medusa.modules.workflow.entity.WorkflowInstance;
import com.medusa.modules.workflow.repository.WorkflowInstanceRepository;
import com.medusa.modules.workflow.repository.WorkflowTaskRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Looks for steps whose due time has passed, and escalates or rejects each once (decision 51). Each
 * approval is handled in its own transaction under its lock, and is checked again once locked, so
 * two checks at once, on one installation or two, change it once. When the owning module refuses a
 * rejection, the approval stays as it was and is tried again at the next check.
 */
@Service
public class Deadlines {

    static final int BATCH = 100;

    private static final Logger LOG = LoggerFactory.getLogger(Deadlines.class);

    private final WorkflowTaskRepository tasks;
    private final WorkflowInstanceRepository instances;
    private final ApprovalEngine engine;
    private final ModuleStatus modules;
    private final TransactionTemplate transaction;
    private final Clock clock;

    Deadlines(WorkflowTaskRepository tasks, WorkflowInstanceRepository instances, ApprovalEngine engine,
            ModuleStatus modules, PlatformTransactionManager transactions, Clock clock) {
        this.tasks = tasks;
        this.instances = instances;
        this.engine = engine;
        this.modules = modules;
        this.transaction = new TransactionTemplate(transactions);
        this.clock = clock;
    }

    /** Runs every minute by default; {@code medusa.workflow.deadline-check} changes it. */
    @Scheduled(initialDelayString = "${medusa.workflow.deadline-check:PT1M}",
            fixedDelayString = "${medusa.workflow.deadline-check:PT1M}")
    void check() {
        handleDue(clock.instant());
    }

    /**
     * Handles every step overdue at {@code now}.
     *
     * @return how many approvals changed
     */
    public int handleDue(Instant now) {
        if (!modules.isActive(WorkflowModule.ID)) {
            return 0;
        }
        int changed = 0;
        Set<UUID> failed = new HashSet<>();
        while (true) {
            List<Object[]> due = tasks.overdue(now, PageRequest.of(0, BATCH + failed.size()));
            List<Object[]> fresh = due.stream().filter(row -> !failed.contains((UUID) row[0])).toList();
            if (fresh.isEmpty()) {
                return changed;
            }
            for (Object[] row : fresh) {
                UUID instanceId = (UUID) row[0];
                UUID organizationId = (UUID) row[1];
                try {
                    Boolean done = transaction.execute(status -> instances
                            .lockByIdAndOrganizationId(instanceId, organizationId)
                            .map(instance -> handle(instance, now)).orElse(false));
                    if (Boolean.TRUE.equals(done)) {
                        changed++;
                    } else {
                        failed.add(instanceId);
                    }
                } catch (RuntimeException e) {
                    LOG.warn("Approval {} is overdue but could not be escalated or rejected: {}", instanceId,
                            e.getMessage());
                    failed.add(instanceId);
                }
            }
        }
    }

    private boolean handle(WorkflowInstance instance, Instant now) {
        return engine.overdue(instance, engine.steps(instance), now);
    }
}
