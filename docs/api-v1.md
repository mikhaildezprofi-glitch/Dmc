# DMC Control API v1

Status: draft contract for the first single-device vertical slice. This is an implementation target, not a deployed service.

Base path: `/v1`  
Transport: HTTPS only. Request and response bodies use UTF-8 JSON unless an endpoint explicitly streams a bounded binary payload.

## Authentication
- Enrollment uses a one-time enrollment code created by the account owner. Codes are short-lived, single-use and stored hashed server-side.
- Before enrollment, the worker creates an ECDSA P-256 signing key in Android Keystore. It sends only the public key as Base64-encoded X.509 SubjectPublicKeyInfo DER (`device_public_key_spki_base64`). The private key never leaves the device.
- Successful enrollment returns a device identifier, server-assigned key ID and a device-scoped access token. The token is shown once, stored using Android Keystore-backed protection where supported, and never logged.
- All subsequent device endpoints require `Authorization: Bearer <device-token>`.
- Tokens are revocable and scoped to one device. The server stores only a verifier/hash where practical.
- Customer API credentials are separate from worker credentials and are not part of this worker API.

## Endpoints

### POST /devices/enroll

Enroll a device using a one-time code.

Request fields: `enrollment_code`, `app_version`, `platform`, `device_public_key_spki_base64`, `capability_profile`, `owner_policy`.

Response: `device_id`, `key_id`, `access_token`, `token_expires_at`, `recovery_code`, `recovery_code_notice`, `server_time`. The recovery code is shown once, stored hashed by the server, and rotated after recovery.

The endpoint must validate the public key as P-256 SPKI, rate-limit attempts, consume the code atomically, and reject duplicate enrollment unless the owner explicitly re-enrolls.

### POST /devices/heartbeat

Authenticated device liveness and bounded telemetry.

Request fields: `app_version`, `worker_state`, `capability_profile_version`, `available_resources`, `thermal_status`, `battery_percent`, `charging`, `network_class`, `observed_at`.

Response: `server_time`, `poll_after_seconds`, `policy_revision`, `control_state`. The v1 worker heartbeat is validated against bounded field types and enums. The server stores a normalized telemetry snapshot and coalesces routine D1 writes to at most one per 60 seconds, while immediately persisting safety-state changes (charging, battery threshold, network class or thermal state). The current poll interval is 60 seconds.

Do not collect continuous location, contacts, installed-app lists or unrelated personal telemetry.

### POST /tasks/lease

Ask for at most one compatible task. The server performs eligibility and scheduling; the worker does not choose arbitrary jobs.

Request: `capability_profile`, `available_resources`, `owner_policy_revision`, `supported_protocol_versions`, `supported_modules`.

Response is either `{ "task": null, "retry_after_seconds": n }` or a task envelope with a unique attempt and lease expiry. The server must not lease work that violates current owner policy or device safety limits. Each task has a bounded attempt budget (default 3, maximum 10), an optional absolute deadline, a priority in the range -100..100, and a server-controlled retry time. A lease increments `attempt_count`; an expired lease or retryable worker failure returns the task to `queued` only while attempts remain and the deadline has not passed. Retry delay is exponential from 15 seconds and capped at 300 seconds. Tasks that exhaust attempts or pass their deadline become terminal `failed` tasks. Queue order is priority descending, then issue time ascending; a task is not eligible before `next_attempt_at`. The first CPU module requires a fresh heartbeat no older than five minutes, Wi-Fi, charging, battery at least 40%, and thermal state `none` or `light`. The scheduler also requires at least one reported CPU slot and checks the task's `requirements_json.min_memory_mb` against the worker's latest available-memory telemetry before leasing; capacity mismatches remain queued for another eligible worker. It enforces a hard per-device active-lease cap of one in v1, matching the Android executor's single-task implementation. The cap is rechecked inside the conditional lease update, so concurrent polling requests cannot exceed it. Higher concurrency remains disabled until the Android executor supports and tests parallel work. Older Android versions that report thermal state as `unknown` remain telemetry-only until a safe temperature signal is available.

### POST /tasks/{task_id}/result

Submit one result for the active lease.

Request: result envelope defined in `protocol-v1.md`.

Response: `accepted`, `verification_state`, `server_time`. The server rejects results submitted after either the lease expiry or task deadline, and finalization rechecks both conditions atomically. Acceptance for transport does not imply billable success; only a later verified terminal state can be billable. Successful lease, verified completion and lease-expiry transitions are also written to the immutable `task_attempt_events` audit table. These are server-observed events, not worker-reported performance claims.

### POST /tasks/{task_id}/fail

Report a bounded failure code and attempt ID. Do not accept arbitrary stack traces or unrestricted diagnostic dumps. The server decides whether to retry, expire or quarantine.

### POST /devices/pause

Immediately pause new leases. An in-progress task is stopped at a safe checkpoint or cancelled according to its module contract.

### POST /devices/resume

Resume only if the owner has explicitly re-enabled participation and all device policy checks pass.

### POST /devices/revoke

Revoke the device credential and terminate outstanding leases. This operation must be owner-authorized through a separate account session, not merely the device token being revoked.

## Common error envelope

```json
{
  "error": {
    "code": "LEASE_EXPIRED",
    "message": "The task lease is no longer valid",
    "retryable": false,
    "request_id": "opaque-request-id"
  }
}
```

Error codes are stable machine identifiers. Messages are safe for display and must not expose secrets or internal stack traces.

## HTTP semantics
- `400`: malformed or invalid request.
- `401`: missing/invalid credential.
- `403`: authenticated but policy/permission denied.
- `404`: unknown resource.
- `409`: state conflict, duplicate enrollment or stale attempt.
- `410`: expired enrollment code or lease.
- `413`: payload exceeds configured limit.
- `429`: rate limit.
- `5xx`: transient server failure; clients use bounded exponential backoff with jitter.

## First implementation scope

Implement only enrollment, heartbeat, lease polling, result submission, fail and pause/resume. Device revocation is an owner-side control-plane operation. Customer billing, payout and marketplace endpoints are explicitly out of scope.
