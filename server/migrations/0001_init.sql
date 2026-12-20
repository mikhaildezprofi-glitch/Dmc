CREATE TABLE IF NOT EXISTS enrollment_codes (
  code_hash TEXT PRIMARY KEY,
  expires_at TEXT NOT NULL,
  created_at TEXT NOT NULL,
  used_at TEXT
);
CREATE TABLE IF NOT EXISTS devices (
  device_id TEXT PRIMARY KEY,
  key_id TEXT NOT NULL UNIQUE,
  public_key_b64 TEXT NOT NULL,
  token_hash TEXT NOT NULL UNIQUE,
  status TEXT NOT NULL CHECK(status IN ('active','paused','revoked','quarantined')),
  created_at TEXT NOT NULL,
  token_expires_at TEXT NOT NULL,
  last_seen TEXT,
  telemetry_json TEXT,
  owner_policy_json TEXT NOT NULL DEFAULT '{}'
);
CREATE TABLE IF NOT EXISTS tasks (
  task_id TEXT PRIMARY KEY,
  status TEXT NOT NULL CHECK(status IN ('queued','leased','verified','failed','expired')),
  input_b64 TEXT NOT NULL,
  input_sha256 TEXT NOT NULL,
  module_id TEXT NOT NULL,
  module_version TEXT NOT NULL,
  module_digest TEXT NOT NULL,
  requirements_json TEXT NOT NULL,
  limits_json TEXT NOT NULL,
  issued_at TEXT NOT NULL,
  lease_expires_at TEXT,
  device_id TEXT,
  attempt_id TEXT,
  result_json TEXT,
  failure_code TEXT,
  completed_at TEXT
);
CREATE INDEX IF NOT EXISTS idx_tasks_queue ON tasks(status, issued_at);
CREATE INDEX IF NOT EXISTS idx_tasks_device ON tasks(device_id, status);
