# DMC Security Baseline

Status: mandatory design constraints for the prototype.

## Trust boundaries

- Customer/API clients are untrusted.
- Worker devices are semi-trusted and may be rooted, modified, offline or malicious.
- The control plane is authoritative for identity, leases, state transitions, verification and accounting.
- Task modules and model artifacts are trusted only after provenance, digest and signature checks.

## Worker execution

- No root requirement and no root-dependent feature.
- No arbitrary customer code, shell, dynamic plugin loading or unrestricted filesystem access.
- Execute only allow-listed, signed, version-pinned modules.
- Isolate task data in app-private storage; delete it after completion/expiry.
- Enforce CPU, RAM, wall-clock, input/output and concurrency limits.
- Use Android platform sandboxing; treat it as risk reduction, not a perfect hostile-code sandbox.

## Data protection

- Do not send credentials, API keys, personal data or confidential customer data to workers in the initial stage.
- Minimize payloads and retain them only as long as necessary.
- Encrypt transport; protect stored data and backups.
- Keep customer identity separate from worker telemetry where possible.
- Define deletion, retention, incident response and access-audit policies before commercial beta.

## Device-owner controls

Participation must be opt-in and immediately pausable. Expose settings for Wi-Fi-only operation, charging-only operation, minimum battery, temperature ceiling, maximum CPU load, allowed workload classes and quiet hours. Stop or throttle work when the OS reports thermal stress, battery constraints or resource pressure.

## Credentials and control plane

- Short-lived device-scoped tokens; rotation and revocation.
- No secrets in source control, logs, analytics or APK resources.
- Least-privilege service credentials and separate development/test/production environments.
- Validate all inputs and state transitions server-side.
- Rate-limit enrollment, polling and result submission.
- Audit privileged actions and ledger changes.

## Integrity and fraud

- Validate module and payload digests.
- Verify lease ownership and expiry.
- Use deterministic recomputation or duplicate execution where economically justified.
- Maintain a reputation score with explainable evidence and appeal path.
- Do not pay for unverified, duplicate, stale or malformed results.
- Quarantine suspicious workers without deleting audit evidence.

## Release gate

No external customer data or real-money payouts until a threat model, privacy review, abuse cases, recovery procedures and security tests have been reviewed.
