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


## Android CI signing continuity (2026-12-20)

- Test APKs use a branch-scoped GitHub Actions cache entry at `~/.android/debug.keystore` (cache key `dmc-android-debug-signing-v1-${github.ref_name}`).
- The workflow restores the key before Gradle and creates it only on a cache miss. The first successful build on this branch populated the cache.
- This is a temporary test-build continuity mechanism, not a production signing-key custody solution. Cache eviction or expiry can still break updates. Before distributing a production worker, move to a permanent release keystore stored in protected GitHub Actions secrets and configure release signing.
- Build 0.3.6: commit `127fad3e5815f8549a778dbbed382e53b4d30e79`, workflow run `50642849325`, successful Android build and unit tests. APK SHA-256: `7bedb748a3626cce5d8d6ed7bd144f305710b5c9c553febb579e9346390ba5e6`. APK v2 signer certificate SHA-256: `872cadd8b6be857065a3984b222a14be4b36bd4e0f050d6733e003ca134b9dbd`.
