# DMC Implementation Plan

Status: next engineering sequence after the foundation specification.

## Phase A — Contract hardening

- Validate both JSON Schemas with a Draft 2020-12 validator.
- Validate the OpenAPI document and all relative schema references.
- Add positive and negative protocol test vectors.
- Resolve signature byte encoding and verify Android Keystore compatibility.
- Freeze v1 field names only after these checks pass.

## Phase B — Control-plane prototype

Implement a minimal API with:
- one-time device enrollment;
- device public-key registration;
- device heartbeat;
- one-task lease polling;
- result submission and verification state;
- pause/revoke;
- append-only audit events.

Use synthetic data and test-only credits. Keep all secrets out of source control. Do not expose public customer API in this phase.

## Phase C — Android worker prototype

- Kotlin Android application with a small owner-controlled UI.
- Device enrollment and credential storage.
- Capability and resource reporting.
- Polling with bounded backoff.
- One signed, deterministic CPU task module.
- Result submission and safe retry.
- Pause, revoke, thermal and battery enforcement.

## Phase D — Reliability and performance

- Test process death, network loss, expired leases and duplicate submissions.
- Measure sustained CPU throughput, temperature and battery drain on the S23 FE.
- Verify task results independently.
- Record p50/p95 completion time, availability and failure rate.
- Do not infer NPU/GPU support from chipset marketing; test a real supported runtime path.

## Mobile-only development workflow

The source of truth is GitHub. Changes are made on feature branches. Android builds and tests may run in GitHub Actions when the workflow is added and verified. The phone is the first runtime test device. No local computer, ADB, root or unrelated existing repository is required for the product's runtime.

## Stop conditions

Stop before external deployment if schema validation fails, signing cannot be verified, device policies can be bypassed, payload limits are unenforced, duplicate settlement is possible, or measured device heat/battery cost makes the workload unsafe or uneconomic.
