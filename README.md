# Distributed Mobile Compute (DMC)

An independent, mobile-first distributed compute platform. Active development takes place on `foundation/dmc-protocol-v1`.

## Project boundaries

- Built independently from a clean slate. Legacy repositories and infrastructure are not dependencies and are not modified.
- Android devices are the initial compute workers; first physical validation target is Samsung Galaxy S23 FE.
- Development is mobile-first and does not require a desktop at runtime.
- Cloudflare Workers and D1 provide the control plane; actual compute runs on enrolled devices.
- Initial workloads use synthetic, non-confidential data and an allow-listed deterministic CPU module.
- No customer data, real-money payouts, paid infrastructure or SLA promises before security, privacy and unit-economics gates pass.

## Repository layout

- `app/` — Kotlin Android Worker, device identity, server connection and bounded remote task execution.
- `server/worker/` — Cloudflare Worker control API.
- `server/migrations/` — ordered D1 schema migrations.
- `server/verifier/` — independent Python result verifier.
- `docs/` — architecture, protocol, security, deployment, economics, reliability and roadmap.
- `schemas/` — JSON Schema task/result envelopes.
- `openapi/` — API contract.
- `scripts/` — contract and SQLite migration smoke tests.
- `.github/workflows/` — contract validation, Android build and manual control-plane deployment.

## Current implementation

### Android Worker

- Generates a device signing key in Android Keystore; the private key is not exported.
- Supports one-time enrollment and recovery-code rotation/recovery.
- Stores the device token using Android Keystore-backed protection.
- Sends bounded heartbeat telemetry.
- Requests one task at a time, verifies the allow-listed module digest and input digest, executes `dmc.cpu.sha256@1.0.0`, signs the result and submits it.
- Enforces conservative local conditions: Wi-Fi, charging, minimum battery and thermal safety.
- WorkManager heartbeat is deferrable; continuous background compute is not promised because Android limits long-running background services.

### Control plane

- Cloudflare Worker API with D1 device registry and task queue.
- Enrollment codes are single-use and stored hashed.
- Device-scoped tokens and P-256 public-key registration.
- Heartbeat validation and telemetry write coalescing.
- Server-side safety gate, CPU/RAM eligibility, single active lease per device, bounded retries and deadlines.
- Result signature verification plus independent recomputation of the deterministic SHA-256 task.
- Immutable attempt events for successful leases, verified completions and expired leases.

### Verification and tests

The contract-validation workflow has passed on the latest validated source revision before the current Android build completes. It checks schemas, the independent verifier, SQLite migration/retry/audit behavior and a Wrangler Worker dry run. The Android build is tracked separately; consult the latest Actions run before treating the current revision as build-verified.

## Deployment state and limitations

A Cloudflare prototype Worker and D1 database exist. The deployed Worker is an earlier revision. The latest repository Worker source requires migrations `0003_bounded_task_retries.sql` and `0004_attempt_audit_events.sql`, followed by a controlled deployment. That deployment is not complete: the manual GitHub Actions workflow still requires DMC-scoped `CLOUDFLARE_API_TOKEN` and `CLOUDFLARE_ACCOUNT_ID` repository secrets.

Do not confuse successful local/CI compilation with a live deployment. The prototype is not yet a commercial marketplace, does not accept customer workloads and does not process payments or payouts.

## Roadmap

1. Complete controlled deployment and verify the current Worker/D1 schema in production.
2. Repeat end-to-end server-to-phone execution and test pause, recovery, retries, expiry and device safety.
3. Measure sustained throughput, temperature, battery drain, network interruptions and real availability on the S23 FE.
4. Add duplicate execution and cross-worker verification before reputation or payment decisions.
5. Validate workload unit economics before inviting external providers or customers.

See [docs/roadmap.md](docs/roadmap.md) and [docs/deployment.md](docs/deployment.md).
