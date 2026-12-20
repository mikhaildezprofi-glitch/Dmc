# DMC server deployment and first end-to-end test

This is a test-only Cloudflare Worker + D1 control plane. It handles device enrollment, bearer-token authentication, heartbeat, one-task leasing, and deterministic result verification. It is not production-ready and does not handle billing or customer payloads.

## Cloudflare setup (new DMC resources only)

1. Create a D1 database named `dmc-control-plane` in the Cloudflare dashboard.
2. Copy its database ID into `server/wrangler.jsonc`, replacing `REPLACE_WITH_D1_DATABASE_ID`.
3. In the repository settings, add Actions secrets `CLOUDFLARE_API_TOKEN` (Worker Scripts + D1 edit permissions), `CLOUDFLARE_ACCOUNT_ID`, and a new random `DMC_ADMIN_TOKEN` dedicated to this DMC server.
4. Add Worker secret `DMC_ADMIN_TOKEN` using Wrangler: `npx wrangler secret put DMC_ADMIN_TOKEN` from the `server` directory.
5. Run the deploy workflow. The Worker URL will be `https://dmc-control-plane.<your-account-subdomain>.workers.dev`.

Do not reuse tokens from other projects. Create a dedicated Cloudflare API token for this repository.

## Initialize the database

From the `server` directory, run:

```sh
npx wrangler d1 migrations apply dmc-control-plane --remote
```

The deploy workflow deploys the Worker; apply migrations once after the D1 database is created.

## Create a one-time enrollment code

```sh
curl -X POST "https://YOUR-WORKER.workers.dev/v1/admin/enrollment-codes" \
  -H "Authorization: Bearer YOUR_DMC_ADMIN_TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"ttl_seconds":3600}'
```

Use the returned `enrollment_code` in the Android app. The server stores only its SHA-256 hash and consumes it on enrollment.

## First remote task

`TEST_MODE=true` queues one synthetic SHA-256 task on successful enrollment. The Android worker leases it, computes the digest locally, signs the result with its Android Keystore key, and submits it. The server independently recomputes the expected output and verifies the ECDSA signature before marking the task `verified`.

Check `GET /health` for service health. The Worker has no public task-creation route; the test task is created only as part of the test enrollment path.

## Current test limitations

- The Worker is a single-region prototype backed by D1.
- Lease recovery, multi-worker scheduling fairness, token rotation, account ownership, abuse controls and full schema validation remain future work.
- Test mode is enabled intentionally for the first synthetic end-to-end test. Disable it before any real use.
- HTTP 202 with `verification_state=verified` is a successful cryptographic + deterministic verification result, not a payment event.
