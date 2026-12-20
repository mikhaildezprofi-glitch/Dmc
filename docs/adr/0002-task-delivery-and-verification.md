# ADR 0002: At-least-once task delivery with idempotent settlement

- Status: accepted for prototype
- Date: 2026-12-20

## Context

Mobile workers can disconnect, be killed by Android, lose network access or finish after a lease has expired. Exactly-once execution cannot be guaranteed across these failure modes.

## Decision

- Task delivery is at-least-once.
- Every delivery has a unique attempt ID and server-issued lease.
- Workers may execute more than once after recovery/retry.
- The control plane accepts at most one verified terminal success per task.
- Accounting is a separate idempotent operation and can occur only after verification.
- Expired or stale attempts may be retained for diagnostics but cannot be paid.

## Consequences

The system must tolerate duplicate computation. Task modules should be deterministic where possible and side-effect free. Non-deterministic workloads require workload-specific verification policies. The protocol does not claim exactly-once execution.
