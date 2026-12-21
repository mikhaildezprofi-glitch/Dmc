#!/usr/bin/env python3
"""SQLite smoke tests for the DMC task scheduling migrations."""
from pathlib import Path
import sqlite3

ROOT = Path(__file__).resolve().parents[1]
db = sqlite3.connect(":memory:")
for name in (
    "0001_init.sql",
    "0002_device_recovery.sql",
    "0003_bounded_task_retries.sql",
    "0004_attempt_audit_events.sql",
):
    db.executescript((ROOT / "server" / "migrations" / name).read_text(encoding="utf-8"))

insert = """INSERT INTO tasks(
 task_id,status,input_b64,input_sha256,module_id,module_version,module_digest,
 requirements_json,limits_json,issued_at
) VALUES(?, 'queued', '', '', 'dmc.cpu.sha256', '1.0.0', 'digest', '{}', '{}', ?)"""
db.execute(insert, ("retry-test", "2026-01-01T00:00:00.000Z"))
row = db.execute(
    "SELECT attempt_count,max_attempts,priority,next_attempt_at,deadline_at FROM tasks WHERE task_id=?",
    ("retry-test",),
).fetchone()
assert row == (0, 3, 0, None, None), row

db.execute(
    "UPDATE tasks SET status='leased',attempt_count=attempt_count+1,device_id='device',"
    "attempt_id='attempt',lease_expires_at='2026-01-01T00:01:00.000Z' WHERE task_id='retry-test'"
)
db.execute(
    """UPDATE tasks SET
       status=CASE WHEN attempt_count < max_attempts AND (deadline_at IS NULL OR deadline_at>?) THEN 'queued' ELSE 'failed' END,
       next_attempt_at=CASE WHEN attempt_count < max_attempts AND (deadline_at IS NULL OR deadline_at>?)
         THEN strftime('%Y-%m-%dT%H:%M:%fZ','now','+' || min(300,15 * (1 << min(4,max(0,attempt_count-1)))) || ' seconds') ELSE NULL END,
       failure_code='LEASE_EXPIRED',
       completed_at=CASE WHEN attempt_count < max_attempts AND (deadline_at IS NULL OR deadline_at>?) THEN NULL ELSE ? END,
       device_id=NULL,attempt_id=NULL,lease_expires_at=NULL
       WHERE status='leased' AND lease_expires_at IS NOT NULL AND lease_expires_at<=?""",
    ("2026-01-01T00:02:00.000Z",) * 5,
)
state = db.execute(
    "SELECT status,attempt_count,device_id,attempt_id FROM tasks WHERE task_id='retry-test'"
).fetchone()
assert state == ("queued", 1, None, None), state

db.execute("UPDATE tasks SET attempt_count=3,status='leased' WHERE task_id='retry-test'")
db.execute(
    """UPDATE tasks SET status=CASE WHEN attempt_count < max_attempts AND (deadline_at IS NULL OR deadline_at>?) THEN 'queued' ELSE 'failed' END,
       completed_at=CASE WHEN attempt_count < max_attempts AND (deadline_at IS NULL OR deadline_at>?) THEN NULL ELSE ? END
       WHERE task_id='retry-test'""",
    ("2026-01-01T00:02:00.000Z", "2026-01-01T00:02:00.000Z", "2026-01-01T00:02:00.000Z"),
)
assert db.execute("SELECT status FROM tasks WHERE task_id='retry-test'").fetchone()[0] == "failed"

db.execute("INSERT INTO tasks(task_id,status,input_b64,input_sha256,module_id,module_version,module_digest,requirements_json,limits_json,issued_at,priority) VALUES('low','queued','','','m','1','d','{}','{}','2026-01-01T00:00:00.000Z',-1)")
db.execute("INSERT INTO tasks(task_id,status,input_b64,input_sha256,module_id,module_version,module_digest,requirements_json,limits_json,issued_at,priority) VALUES('high','queued','','','m','1','d','{}','{}','2026-01-01T00:00:00.000Z',5)")
selected = db.execute(
    "SELECT task_id FROM tasks WHERE status='queued' ORDER BY priority DESC,issued_at ASC LIMIT 1"
).fetchone()[0]
assert selected == "high", selected
# The lease UPDATE itself enforces the per-device cap atomically.
db.execute("INSERT INTO tasks(task_id,status,input_b64,input_sha256,module_id,module_version,module_digest,requirements_json,limits_json,issued_at,device_id,attempt_id,lease_expires_at) VALUES('cap-1','leased','','','m','1','d','{}','{}','2026-01-01T00:00:00.000Z','device-cap','attempt-1','2099-01-01T00:00:00.000Z')")
db.execute("INSERT INTO tasks(task_id,status,input_b64,input_sha256,module_id,module_version,module_digest,requirements_json,limits_json,issued_at) VALUES('cap-2','queued','','','m','1','d','{}','{}','2026-01-01T00:00:00.000Z')")
cap_update = db.execute("""UPDATE tasks SET status='leased',device_id='device-cap',
    attempt_id='attempt-2',lease_expires_at='2099-01-01T00:01:00.000Z'
    WHERE task_id='cap-2' AND status='queued'
      AND (SELECT COUNT(*) FROM tasks active WHERE active.device_id='device-cap'
        AND active.status='leased' AND active.lease_expires_at>'2026-01-01T00:00:00.000Z') < 1""")
assert cap_update.rowcount == 0, cap_update.rowcount
assert db.execute("SELECT status FROM tasks WHERE task_id='cap-2'").fetchone()[0] == 'queued'

# Attempt audit records are unique per task/attempt/event and immutable.
db.execute("INSERT INTO task_attempt_events(task_id,attempt_id,device_id,event_type,event_at,details_json) VALUES('audit-task','audit-attempt','device-audit','leased','2026-01-01T00:00:00.000Z','{}')")
db.execute("INSERT OR IGNORE INTO task_attempt_events(task_id,attempt_id,device_id,event_type,event_at,details_json) VALUES('audit-task','audit-attempt','device-audit','leased','2026-01-01T00:00:01.000Z','{}')")
assert db.execute("SELECT COUNT(*) FROM task_attempt_events WHERE task_id='audit-task'").fetchone()[0] == 1
try:
    db.execute("UPDATE task_attempt_events SET details_json='{}' WHERE task_id='audit-task'")
    raise AssertionError("audit event update unexpectedly succeeded")
except sqlite3.IntegrityError:
    pass

print("Task migration and retry scheduling smoke tests passed.")
