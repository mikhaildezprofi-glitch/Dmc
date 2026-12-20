# DMC Architecture

Status: foundation draft, version 0.1.  
Scope: mobile-first prototype; no production deployment is authorized by this document.

## Product model

Distributed Mobile Compute (DMC) is a platform that accepts bounded compute jobs from customers, schedules eligible jobs onto enrolled provider devices, verifies outputs, and records provider rewards. The operator runs the control plane and commercial services. A device owner remains in control of participation and resource limits.

## Logical planes

1. **Commercial platform** — customer and provider accounts, API keys, plans, metering, ledger, payouts, support and dispute workflows.
2. **Control plane** — device registry, capability inventory, job intake, scheduler, leases, policy enforcement and audit trail.
3. **Execution plane** — signed, versioned task modules running on Android workers within strict resource limits.
4. **AI plane** — optional inference, embeddings, OCR and vision workloads. It shares job lifecycle semantics but has separate capability and benchmark requirements.
5. **Observability plane** — health, performance, thermal, reliability, fraud and cost telemetry.

## Initial deployment shape

- Android app on a Samsung Galaxy S23 FE as the first worker.
- A small, independently deployed API/control service.
- Persistent relational state for accounts, devices, jobs, leases and ledger entries.
- A queue for dispatch and retry.
- Object storage only when task payloads/results require it.
- No heavy compute in edge functions: compute runs on the enrolled device.

Candidate managed components (not yet selected): Cloudflare Workers, D1, Queues, Durable Objects, R2 and KV. Selection is conditional on current free-tier quotas, data-region requirements, operational limits and measured cost. Do not provision them until the quota/cost review is complete.

## Job lifecycle

`created -> validated -> queued -> leased -> running -> submitted -> verifying -> succeeded | rejected`

Failure paths include `retryable_failed`, `expired`, `cancelled` and `quarantined`. A lease has an expiry and a unique attempt ID. A job may be retried, but payment is recorded only once for an accepted result.

## Scheduling

The scheduler filters by hard requirements first (runtime/module compatibility, memory, capability, policy and data constraints), then scores eligible workers using estimated completion time, reliability, thermal headroom, network quality and expected cost. Worker availability is opportunistic; connected-device count is not equivalent to continuously available capacity.

## Initial workload strategy

Start with independent, bounded tasks: image transforms, embeddings, classification and CPU batch jobs. Do not begin by splitting one large LLM across phones over the public internet. Keep CPU compute and AI inference as separate execution profiles behind a common task envelope.

## Explicit non-goals for the first milestone

- Desktop or server nodes.
- Arbitrary customer code execution on phones.
- Confidential customer datasets or secrets on worker devices.
- Guaranteed uptime or SLA.
- Real-money payouts before fraud, ledger and legal reviews.
- Production scale or paid infrastructure before measured economics.
