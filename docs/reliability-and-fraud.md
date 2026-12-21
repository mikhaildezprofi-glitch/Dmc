# Reliability and Fraud Signals v1

## What the control plane records

The immutable `task_attempt_events` table records:
- `leased`: a device received a specific task attempt.
- `verified`: the server accepted the device signature and independently recomputed the deterministic output.
- `lease_expired`: the task lease expired before a verified result was accepted.

Events contain task/attempt/device IDs, server timestamp and bounded metadata. They do not contain task input, output payloads, personal data or continuous device telemetry. Database triggers reject UPDATE and DELETE.

## Initial reporting query

```sql
SELECT
  device_id,
  SUM(CASE WHEN event_type='leased' THEN 1 ELSE 0 END) AS leases,
  SUM(CASE WHEN event_type='verified' THEN 1 ELSE 0 END) AS verified,
  SUM(CASE WHEN event_type='lease_expired' THEN 1 ELSE 0 END) AS expired,
  ROUND(
    100.0 * SUM(CASE WHEN event_type='verified' THEN 1 ELSE 0 END) /
    NULLIF(SUM(CASE WHEN event_type IN ('verified','lease_expired') THEN 1 ELSE 0 END), 0),
    2
  ) AS observed_completion_pct
FROM task_attempt_events
GROUP BY device_id
ORDER BY observed_completion_pct DESC;
```

This is an operational signal, not a final reputation score. It excludes worker-reported failures and does not prove that a device is honest outside the deterministic modules the server independently recomputes. Do not use it alone for payments, access bans or public rankings.

## Fraud controls still required

- Periodic duplicate execution on a second independently enrolled device.
- Challenge tasks with server-known expected outputs.
- Rate limits and anomaly detection for enrollment, heartbeat, lease and result endpoints.
- Device/key revocation and audit review workflow.
- Cross-check reported duration and memory against broad plausibility bounds; never treat those device-reported measurements as proof.
- Appeal and quarantine process before any provider penalty.

## D1 write estimate

The current four registered devices, if all continuously active, produce at most 5,760 routine heartbeat writes/day at the one-minute coalescing interval, before safety-state changes. Audit events add approximately two writes per completed or expired attempt (one lease event and one terminal event). Therefore, with `N` attempts/day, planning load is approximately `5,760 + 2N` writes/day for four continuously active devices. This is a capacity estimate, not observed usage. Actual load should be taken from D1 metrics before expanding the fleet.
