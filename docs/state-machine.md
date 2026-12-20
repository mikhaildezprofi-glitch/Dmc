# DMC Job and Device State Machines

Status: draft. The control plane is authoritative for all transitions.

## Job states

| State | Meaning | Allowed next states |
|---|---|---|
| `created` | Customer or test harness created a job | `validated`, `rejected`, `cancelled` |
| `validated` | Schema, policy, module and limits passed | `queued`, `cancelled` |
| `queued` | Waiting for an eligible worker | `leased`, `cancelled`, `expired` |
| `leased` | A worker owns a time-bounded attempt | `running`, `queued`, `expired`, `cancelled` |
| `running` | Worker reports execution started | `submitted`, `retryable_failed`, `expired`, `cancelled` |
| `submitted` | Result envelope received | `verifying`, `rejected` |
| `verifying` | Verification is in progress | `succeeded`, `rejected`, `retryable_failed`, `quarantined` |
| `succeeded` | Result accepted as correct | terminal |
| `rejected` | Invalid or incorrect result | terminal or new attempt under explicit policy |
| `retryable_failed` | Attempt failed for a retryable reason | `queued`, `expired`, `cancelled` |
| `expired` | Deadline/lease policy elapsed | terminal |
| `cancelled` | Authoritatively cancelled | terminal |
| `quarantined` | Held for fraud/security review | terminal pending manual review |

## Invariants

1. Every transition is validated server-side and written with an audit event.
2. A worker can report observations, but cannot authoritatively change job state.
3. Every lease has one task ID, one attempt ID, one worker ID, an issue time and an expiry.
4. A lease can be claimed only once. Expired leases cannot be revived.
5. A job can have multiple attempts, but at most one accepted billable result.
6. Result submission and ledger settlement are separate operations.
7. A cancellation prevents future leases and prevents a late result from becoming billable.
8. Unknown state transitions fail closed and create an audit event.

## Device states

`pending_enrollment -> active -> paused -> active`

Additional states: `revoked`, `quarantined`, `offline`. Revoked credentials cannot be restored; re-enrollment creates a new credential lifecycle. Offline is a derived liveness condition, not a worker-controlled permanent state.

## Lease expiry and recovery

- The server owns lease expiry and uses server time.
- A worker must stop work when it detects expiry or receives cancellation.
- If a worker disappears, the server waits until lease expiry plus a small configured grace period, then marks the attempt expired and may requeue the job.
- A late result is recorded for diagnostics but rejected for settlement.
- Retry count, total deadline and duplicate-compute budget are bounded per job.

## Accounting invariant

Only a transition to verified `succeeded` can create a provider earning. The ledger entry uses a unique idempotency key and immutable source references. Replaying a result, retrying verification or replaying a settlement event must never create a second earning.
