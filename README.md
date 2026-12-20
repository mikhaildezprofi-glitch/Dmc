# Distributed Mobile Compute (DMC)

An independent, mobile-first distributed compute platform. The active foundation is developed on `foundation/dmc-protocol-v1`.

## Project boundaries

- Built from a clean slate; legacy projects are read-only references only.
- Android devices are the initial compute workers; first validation target is Samsung Galaxy S23 FE.
- No desktop dependency for the current development stage.
- No production infrastructure, paid services, customer payloads or real-money payouts until the relevant reviews pass.
- Cloud services are control-plane candidates only; actual compute runs on enrolled devices.

## Repository layout

- `app/` — Kotlin Android Worker prototype.
- `docs/` — architecture, protocol, security, threat model, economics and roadmap.
- `schemas/` — JSON Schema task/result envelopes.
- `openapi/` — worker control API contract.
- `scripts/` — contract validation.
- `.github/workflows/` — contract checks and Android build/test workflows.

## Current status

Foundation specifications and initial Android app scaffold are committed. The Android app currently creates a local Android Keystore device signing key and displays its public key. It does not enroll with a server, accept remote jobs or execute customer work.

CI workflows have been added, but their first successful GitHub Actions run has not yet been observed. Do not treat the project as build-verified until the workflows complete successfully.

## Next milestone

Validate the API contract and Android build, then implement the control-plane prototype and a single deterministic CPU task. Test only with synthetic data and test-only credits.
