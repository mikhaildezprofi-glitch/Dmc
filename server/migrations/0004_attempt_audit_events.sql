-- Append-only attempt events for server-verifiable reliability and fraud review.
-- No customer payloads or personal telemetry are stored in this table.
CREATE TABLE IF NOT EXISTS task_attempt_events (
  event_id INTEGER PRIMARY KEY AUTOINCREMENT,
  task_id TEXT NOT NULL,
  attempt_id TEXT NOT NULL,
  device_id TEXT NOT NULL,
  event_type TEXT NOT NULL CHECK(event_type IN ('leased','verified','lease_expired')),
  event_at TEXT NOT NULL,
  details_json TEXT NOT NULL DEFAULT '{}',
  UNIQUE(task_id, attempt_id, event_type)
);
CREATE INDEX IF NOT EXISTS idx_attempt_events_device_time
  ON task_attempt_events(device_id, event_at);
CREATE INDEX IF NOT EXISTS idx_attempt_events_task
  ON task_attempt_events(task_id, attempt_id);
