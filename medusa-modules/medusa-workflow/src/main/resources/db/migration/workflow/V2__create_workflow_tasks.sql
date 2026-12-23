-- Running approvals (V2 Phase 10, Step 2): tasks people decide, and the history of each approval.

-- The position of the step that is waiting for decisions; null when the approval is finished.
ALTER TABLE workflow_instances ADD COLUMN current_step integer;
UPDATE workflow_instances SET current_step = 0 WHERE status = 'RUNNING';
ALTER TABLE workflow_instances ADD CONSTRAINT ck_workflow_instances_current_step
    CHECK ((status = 'RUNNING') = (current_step IS NOT NULL) AND (current_step IS NULL OR current_step >= 0));

-- One task for each assignee of a step that applies. CLOSED: no longer needed, because the step or
-- the approval was decided without it.
CREATE TABLE workflow_tasks (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    instance_id     uuid          NOT NULL,
    step_index      integer       NOT NULL,
    step_key        varchar(40)   NOT NULL,
    step_name       varchar(100)  NOT NULL,
    assignee_type   varchar(10)   NOT NULL,
    assignee_value  varchar(100)  NOT NULL,
    status          varchar(20)   NOT NULL,
    decided_by      uuid,
    comment         varchar(1000),
    created_at      timestamptz   NOT NULL,
    finished_at     timestamptz,
    version         bigint        NOT NULL,
    CONSTRAINT uq_workflow_tasks_assignee UNIQUE (instance_id, step_index, assignee_type, assignee_value),
    CONSTRAINT uq_workflow_tasks_organization UNIQUE (organization_id, id),
    CONSTRAINT ck_workflow_tasks_status CHECK (status IN ('OPEN', 'APPROVED', 'REJECTED', 'CLOSED')),
    CONSTRAINT ck_workflow_tasks_assignee_type CHECK (assignee_type IN ('ROLE', 'USER')),
    CONSTRAINT ck_workflow_tasks_decided CHECK ((status IN ('APPROVED', 'REJECTED')) = (decided_by IS NOT NULL)),
    CONSTRAINT ck_workflow_tasks_finished CHECK ((status = 'OPEN') = (finished_at IS NULL)),
    CONSTRAINT ck_workflow_tasks_rejected CHECK (status <> 'REJECTED' OR btrim(comment) <> ''),
    CONSTRAINT fk_workflow_tasks_instance FOREIGN KEY (organization_id, instance_id)
        REFERENCES workflow_instances (organization_id, id)
);
-- A person decides at most one task of a step, so ALL needs as many people as tasks.
CREATE UNIQUE INDEX uq_workflow_tasks_one_per_person
    ON workflow_tasks (instance_id, step_index, decided_by) WHERE decided_by IS NOT NULL;
CREATE INDEX ix_workflow_tasks_open
    ON workflow_tasks (organization_id, assignee_type, assignee_value) WHERE status = 'OPEN';

-- What happened to an approval, in order. Kept for good: rows are never changed or deleted.
CREATE TABLE workflow_history (
    id              uuid          PRIMARY KEY,
    organization_id uuid          NOT NULL,
    instance_id     uuid          NOT NULL,
    sequence        integer       NOT NULL,
    event           varchar(30)   NOT NULL,
    step_key        varchar(40),
    task_id         uuid,
    actor_id        uuid,
    comment         varchar(1000),
    created_at      timestamptz   NOT NULL,
    CONSTRAINT uq_workflow_history_sequence UNIQUE (instance_id, sequence),
    CONSTRAINT ck_workflow_history_event CHECK (event IN ('STARTED', 'STEP_SKIPPED', 'STEP_STARTED',
        'TASK_APPROVED', 'TASK_REJECTED', 'STEP_APPROVED', 'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT fk_workflow_history_instance FOREIGN KEY (organization_id, instance_id)
        REFERENCES workflow_instances (organization_id, id),
    CONSTRAINT fk_workflow_history_task FOREIGN KEY (organization_id, task_id)
        REFERENCES workflow_tasks (organization_id, id)
);

CREATE FUNCTION workflow_history_stays() RETURNS trigger LANGUAGE plpgsql AS $$
BEGIN
    RAISE EXCEPTION 'Workflow history cannot be changed or deleted';
END $$;

CREATE TRIGGER workflow_history_stays
    BEFORE UPDATE OR DELETE ON workflow_history
    FOR EACH ROW EXECUTE FUNCTION workflow_history_stays();
