# DMC Control Plane Deployment

The live prototype is hosted on Cloudflare Workers with D1. The repository deployment workflow is intentionally manual.

## Required GitHub Actions secrets

Configure these repository secrets before running `.github/workflows/deploy-control-plane.yml`:

- `CLOUDFLARE_API_TOKEN`: a DMC-scoped token with Workers Scripts Write and D1 Edit permissions for the DMC account.
- `CLOUDFLARE_ACCOUNT_ID`: the DMC Cloudflare account identifier.

Do not reuse tokens from other projects. Do not store credentials in source files, Wrangler vars, APK resources, or issue comments.

## Deploy procedure

1. Confirm the target branch is `foundation/dmc-protocol-v1`.
2. Review the contract-validation and Android-build workflows.
3. Run the manual `Deploy DMC control plane` workflow.
4. Confirm D1 migrations completed before Worker deployment. The manual workflow applies all pending migrations remotely before publishing the Worker.
5. Verify `GET /health`, then perform read-only API checks.
6. Do not enqueue production/customer work until result verification and operational monitoring are validated.

## Current and pending safety configuration
- Migrations `0003_bounded_task_retries.sql` and `0004_attempt_audit_events.sql` are required before the matching Worker source is deployed. They add bounded retries/deadlines/priority and immutable attempt audit events. The manual deployment workflow applies all pending migrations before Worker deployment; do not deploy the new source separately against the old schema.

- `TEST_MODE=false` is active in the live Worker and configured in `server/wrangler.jsonc`.
- The repository now contains stricter device-lease checks: heartbeat no older than five minutes, Wi-Fi, charging, battery >=40%, and thermal state `none` or `light`.
- The repository now validates heartbeat fields and coalesces routine D1 writes to one per minute unless a safety-relevant state changes.
- These source-code changes are **not yet deployed**. The deployment workflow currently lacks its required DMC-scoped GitHub Actions credentials; the previous deployment attempt confirmed they are absent. Do not describe the stricter lease checks as live until a successful deploy run and post-deploy verification.
- Customer data and payouts remain disabled in this prototype.
