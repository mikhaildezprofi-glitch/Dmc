# DMC Roadmap

The roadmap is gated by evidence, not calendar promises.

## Stage 0 — Foundation

- [x] Create a clean, independent repository.
- [x] Record mobile-first scope and legacy-project isolation.
- [x] Draft architecture, threat model, protocol, API and state machines.
- [x] Add task/result JSON Schemas and OpenAPI contract.
- [x] Add contract validation script and GitHub Actions workflow.
- [x] Add initial Kotlin Android Worker scaffold and Android build workflow.
- [ ] Observe successful contract-validation and Android-build workflow runs.
- [ ] Review cryptographic design and validate Android Keystore behavior on S23 FE.
- [ ] Select infrastructure only after free-tier and cost analysis.

Exit: reviewed specifications, passing CI, verified device-key behavior and bounded security baseline.

## Stage 1 — Single-device vertical slice

- [ ] Minimal control API and device registry.
- [ ] Android Worker enrollment on Samsung Galaxy S23 FE.
- [ ] CPU benchmark and capability report.
- [ ] One signed, deterministic, bounded task module.
- [ ] Lease, execute, submit and verify lifecycle.
- [ ] Thermal, battery, pause and revocation tests.

Exit: repeatable verified task completion with safe failure and idempotent accounting.

## Stage 2 — Small pool

- [ ] Test with 3–5 independently controlled devices.
- [x] Queue, scheduling, bounded retries, deadline handling and immutable attempt audit events.
- [ ] Duplicate execution and independent cross-worker verification.
- [ ] Reliability and performance telemetry.
- [ ] AI inference proof of concept as a separate workload profile.

Exit: measured throughput, availability, cost and fraud resistance.

## Stage 3 — Private beta

- [ ] 10–50 devices.
- [ ] Customer API and provider dashboard.
- [ ] Usage metering, ledger and dispute process.
- [ ] Security/privacy review and abuse controls.
- [ ] Positive unit economics on at least one workload.

Exit: repeat customers and sustainable contribution margin.

## Stage 4 — Commercial expansion

- [ ] Payment and payout integrations.
- [ ] Country-specific legal and tax review.
- [ ] Reliable/dedicated pools and published service metrics.
- [ ] Gradual expansion to 100–500 and then 1,000+ devices.

Exit: operational evidence supports any published service commitments.

## Explicit constraints

No desktop dependency in the current phase. No changes to legacy repositories or infrastructure. No real-money payouts, confidential customer data, paid infrastructure or SLA promises before their respective review gates.
