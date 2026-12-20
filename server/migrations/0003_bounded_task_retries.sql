-- Bounded retry scheduling for queued compute tasks.
-- Apply to the DMC D1 database before deploying the matching Worker source.
ALTER TABLE tasks ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0);
ALTER TABLE tasks ADD COLUMN max_attempts INTEGER NOT NULL DEFAULT 3 CHECK (max_attempts BETWEEN 1 AND 10);
ALTER TABLE tasks ADD COLUMN next_attempt_at TEXT;
ALTER TABLE tasks ADD COLUMN deadline_at TEXT;
ALTER TABLE tasks ADD COLUMN priority INTEGER NOT NULL DEFAULT 0 CHECK (priority BETWEEN -100 AND 100);

CREATE INDEX IF NOT EXISTS idx_tasks_ready
  ON tasks(status, priority DESC, next_attempt_at, issued_at);
CREATE INDEX IF NOT EXISTS idx_tasks_deadline
  ON tasks(status, deadline_at);
