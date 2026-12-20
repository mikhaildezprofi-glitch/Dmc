# DMC Task Protocol v1

Status: draft. All fields and limits are subject to implementation tests before being treated as a stable public API.

## Design rules

- Jobs are declarative and select from an allow-listed set of signed task modules.
- Workers never execute arbitrary scripts, shell commands or customer-supplied binaries.
- Every attempt is bounded by time, memory, input size and output size.
- All identifiers are opaque; all state transitions are validated by the control plane.
- Retries are at-least-once delivery with idempotent acceptance and accounting.

## Task envelope

A v1 task contains:

| Field | Meaning |
|---|---|
| `protocol_version` | Exact protocol version, initially `1` |
| `task_id` | Globally unique job identifier |
| `attempt_id` | Unique identifier for this lease/attempt |
| `module_id` | Allow-listed task module identifier |
| `module_version` | Immutable module version |
| `module_digest` | SHA-256 digest of the approved module |
| `input_ref` | Opaque reference to input payload, if any |
| `input_sha256` | SHA-256 digest of exact input bytes |
| `requirements` | CPU/RAM/accelerator/runtime requirements |
| `limits` | Maximum wall time, memory, input and output sizes |
| `issued_at` | Control-plane issue timestamp |
| `lease_expires_at` | Deadline after which the lease is invalid |
| `nonce` | Unpredictable per-attempt value |

## Result envelope

A worker returns `protocol_version`, `task_id`, `attempt_id`, `module_id`, `module_version`, `input_sha256`, `output_ref` or inline bounded output, `output_sha256`, execution duration, resource summary and a worker-authenticated submission proof. The server derives payment from its own accepted state, never from a worker-provided amount.

## State and idempotency

- A task may have multiple attempts, but only one accepted terminal success.
- The server validates the active lease and attempt ID before accepting a result.
- Repeated submissions with the same attempt and digest return the prior acceptance result.
- A stale lease cannot complete or earn payment.
- Ledger writes use a unique idempotency key derived from task and accepted attempt.
- Expired or disconnected attempts may be requeued according to retry policy.

## Verification

Verification levels are workload-specific:
1. Schema, signature, digest, bounds and lease validation.
2. Deterministic recomputation for selected tasks.
3. Randomized canary tasks and duplicate execution across independent workers.
4. Statistical worker reliability scoring and quarantine on suspicious patterns.

A successful HTTP response is not proof that a computation is correct.

## Transport and authentication

Use TLS. Workers receive short-lived, revocable credentials scoped to one device and limited operations. Lease claims and result submissions are authenticated. Secrets must not be embedded in the Android package. Replay protection uses attempt IDs, nonces, expiry and server-side state.

## Initial protocol limits

The first implementation must define conservative configurable ceilings for payload bytes, result bytes, wall time, memory and concurrent leases. Reject unknown protocol versions, modules, fields that affect security, and unsupported accelerator requirements. Never silently downgrade verification.
