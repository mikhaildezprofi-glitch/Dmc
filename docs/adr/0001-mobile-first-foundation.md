# ADR 0001: Clean-slate mobile-first foundation

- Status: accepted
- Date: 2026-12-20

## Context

The project is intended to become a commercial distributed compute network using mobile devices as the initial supply. Existing user projects contain unrelated systems and must remain isolated. Development is currently performed from mobile devices without a desktop computer.

## Decision

- Create a new independent repository and infrastructure.
- Use Android devices as the only initial worker class.
- Use the Samsung Galaxy S23 FE as the first validation device.
- Treat previous projects as read-only reference material only; do not fork, copy, import, depend on, or modify them.
- Define protocol, security, architecture and economics before provisioning production infrastructure.
- Prefer free tiers, but verify current quotas and calculate expected daily/monthly consumption before selecting services.
- Execute actual workloads on mobile workers; use cloud services only for control-plane duties.

## Consequences

The first release is narrower than a general compute marketplace. It can validate enrollment, scheduling, bounded execution and verification without committing to costly infrastructure. Desktop/server workers and commercial payouts are deferred until evidence supports them.
