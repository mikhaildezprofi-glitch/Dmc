# DMC Implementation Plan

Status: foundation and initial Android scaffold committed; first CI execution and target-device validation remain pending.

## Phase A — Contract hardening

- [x] Define task and result JSON Schemas.
- [x] Define worker-facing OpenAPI contract.
- [x] Add positive and negative protocol test vectors.
- [x] Add automated contract validation workflow.
- [ ] Observe successful CI run and fix any validator/reference errors.
- [ ] Freeze v1 field names only after validation passes.
- [ ] Resolve signature byte encoding and verify Android Keystore compatibility on S23 FE.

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

- [x] Create Kotlin Android application scaffold.
- [x] Add local Android Keystore P-256 key generation/signing helper.
- [x] Add conservative worker policy model.
- [x] Add Android build/test workflow.
- [ ] Observe successful Android build and unit-test run.
- [ ] Add owner-controlled enrollment UI and secure token storage.
- [ ] Add capability and resource reporting.
- [ ] Add polling with bounded backoff.
- [ ] Add one signed, deterministic CPU task module.
- [ ] Add result submission and safe retry.
- [ ] Enforce pause, revoke, thermal and battery limits in the executor.

## Phase D — Reliability and performance

- Test process death, network loss, expired leases and duplicate submissions.
- Measure sustained CPU throughput, temperature and battery drain on the S23 FE.
- Verify task results independently.
- Record p50/p95 completion time, availability and failure rate.
- Do not infer NPU/GPU support from chipset marketing; test a real supported runtime path.

## Mobile-only development workflow

The source of truth is GitHub. Changes are made on feature branches. Android builds and tests are configured to run in GitHub Actions. The phone is the first runtime test device. No local computer, ADB, root or unrelated existing repository is required for the product's runtime.

## Stop conditions

Stop before external deployment if schema validation fails, signing cannot be verified, device policies can be bypassed, payload limits are unenforced, duplicate settlement is possible, or measured device heat/battery cost makes the workload unsafe or uneconomic.
