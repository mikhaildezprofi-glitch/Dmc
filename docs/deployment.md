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
4. Confirm D1 migrations completed before Worker deployment.
5. Verify `GET /health`, then perform read-only API checks.
6. Do not enqueue production/customer work until result verification and operational monitoring are validated.

## Current safety configuration

- `TEST_MODE=false` in the live Worker and in `server/wrangler.jsonc`.
- Device compute leases require a heartbeat no older than five minutes, Wi-Fi, charging, battery >=40%, and thermal state `none` or `light`.
- Heartbeat writes are coalesced to one per minute unless a safety-relevant state changes.
- Customer data and payouts remain disabled in this prototype.
