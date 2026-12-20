# DMC Economics and Commercial Model

Status: hypotheses only; no prices, earnings or payouts are promised.

## Roles

- **Provider:** device owner who opts in and chooses resource limits.
- **Customer:** purchases verified compute or AI inference.
- **Operator:** provides control plane, scheduling, verification, support, billing and risk management.

## Candidate products

- Pay-as-you-go batch compute.
- AI inference API for supported models/tasks.
- Reliable pool with measured availability.
- Dedicated pool only after sufficient supply and reliability data.

## Measurement

Do not sell raw phone GHz or device-hours. Define a DMC Compute Unit (DCU) per workload family using versioned benchmark suites and verified useful output. For AI, account for model/version, input/output tokens, context length, latency, success rate and accelerator path. Different workload families need separate calibration.

## Unit economics

For a period:

`Revenue = accepted_billable_work × realized_price_per_unit`

`ProviderPayments = accepted_provider_work × provider_rate`

`GrossContribution = Revenue - ProviderPayments - verification - storage - network - payment fees`

`OperatingProfit = GrossContribution - platform and support costs - fraud losses - taxes`

Model active hours, utilization, task acceptance, failure/retry rate, verification overhead, device availability, thermal throttling, battery cost, payout fees and customer acquisition. A registered device is not necessarily available, and an available device is not necessarily productively utilized.

## Revenue split hypothesis

An initial experiment may model 60% provider / 25% operator / 15% reserve for verification and infrastructure. This is not a commitment. Recalculate from measured cost and market pricing before publishing any rate.

## Market validation

Compare cost per accepted useful result against suitable cloud alternatives, including orchestration, verification, retries and support. Begin with independent batch tasks such as image processing, embeddings and classification. Do not recruit a large provider pool or buy hardware until repeatable demand and positive contribution margin are demonstrated.

## Compliance

Before money movement, review payment-provider availability, identity/KYC requirements, sanctions, consumer terms, tax treatment, worker classification and data protection obligations in every target country. Maintain a double-entry ledger and auditable payout records.
