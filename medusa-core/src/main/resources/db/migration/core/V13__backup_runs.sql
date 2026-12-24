-- Backups the ops/backup script finished (decision 61). The script adds a row after each dump, so
-- the System health page can say how old the newest backup is. A row is never changed.
CREATE TABLE backup_runs (
    id          uuid         PRIMARY KEY DEFAULT gen_random_uuid(),
    finished_at timestamptz  NOT NULL DEFAULT now(),
    file_name   varchar(300) NOT NULL,
    size_bytes  bigint       NOT NULL CHECK (size_bytes >= 0),
    host        varchar(200)
);

CREATE INDEX ix_backup_runs_finished ON backup_runs (finished_at DESC);
