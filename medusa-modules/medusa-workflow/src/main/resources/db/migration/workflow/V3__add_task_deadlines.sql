-- Due times (V2 Phase 10, Step 3). A step may give its tasks a due time; when it passes, the step is
-- escalated once to one other assignee, or the approval is rejected.

ALTER TABLE workflow_tasks ADD COLUMN due_at timestamptz;
-- The one task made when a step was escalated. It has no due time, so a step escalates once.
ALTER TABLE workflow_tasks ADD COLUMN escalation boolean NOT NULL DEFAULT false;
ALTER TABLE workflow_tasks ALTER COLUMN escalation DROP DEFAULT;

ALTER TABLE workflow_tasks DROP CONSTRAINT ck_workflow_tasks_status;
ALTER TABLE workflow_tasks ADD CONSTRAINT ck_workflow_tasks_status
    CHECK (status IN ('OPEN', 'APPROVED', 'REJECTED', 'CLOSED', 'ESCALATED'));
ALTER TABLE workflow_tasks ADD CONSTRAINT ck_workflow_tasks_escalation CHECK (NOT escalation OR due_at IS NULL);

ALTER TABLE workflow_tasks DROP CONSTRAINT uq_workflow_tasks_assignee;
CREATE UNIQUE INDEX uq_workflow_tasks_assignee
    ON workflow_tasks (instance_id, step_index, assignee_type, assignee_value) WHERE NOT escalation;
CREATE UNIQUE INDEX uq_workflow_tasks_escalation
    ON workflow_tasks (instance_id, step_index) WHERE escalation;

-- The person a step was escalated to may have decided another of its tasks.
DROP INDEX uq_workflow_tasks_one_per_person;
CREATE UNIQUE INDEX uq_workflow_tasks_one_per_person
    ON workflow_tasks (instance_id, step_index, decided_by) WHERE decided_by IS NOT NULL AND NOT escalation;

CREATE INDEX ix_workflow_tasks_due ON workflow_tasks (due_at) WHERE status = 'OPEN' AND due_at IS NOT NULL;

ALTER TABLE workflow_history DROP CONSTRAINT ck_workflow_history_event;
ALTER TABLE workflow_history ADD CONSTRAINT ck_workflow_history_event CHECK (event IN ('STARTED', 'STEP_SKIPPED',
    'STEP_STARTED', 'TASK_APPROVED', 'TASK_REJECTED', 'STEP_APPROVED', 'STEP_ESCALATED', 'STEP_TIMED_OUT',
    'APPROVED', 'REJECTED', 'CANCELLED'));
