# DMC Initial Threat Model

Status: first-pass threat inventory for the single-device prototype.

## Assets

- Customer job payloads and outputs.
- Device credentials and enrollment codes.
- Signed task modules and model artifacts.
- Job/lease state and verification evidence.
- Provider balances and accounting ledger.
- Owner policy and device telemetry.

## Adversaries and failure sources

- Malicious or modified worker app/device.
- Customer submitting oversized, malformed or abusive jobs.
- Credential theft, replay and enrollment-code guessing.
- Network interception or replay attempts.
- Compromised task module or artifact distribution.
- Duplicate, fabricated or selectively corrupted results.
- Accidental data exposure through logs, crash reports or object URLs.
- Ordinary Android process death, thermal throttling and network loss.

## Main threats and controls

| Threat | Primary controls | Residual risk |
|---|---|---|
| Stolen worker token | Device-scoped short-lived token, rotation, revocation, TLS, no logs | A compromised device may use token until revoked |
| Replay/duplicate payment | Attempt IDs, nonce, lease expiry, idempotent result and ledger keys | Requires correct transactional implementation |
| Fake output | Deterministic recomputation/canary/duplicate execution | Some workloads are expensive or nondeterministic to verify |
| Malicious task payload | Strict schemas, size limits, allow-listed modules, safe parsers | Parser/runtime vulnerabilities remain possible |
| Device overheating | OS thermal signals, app limits, charging/battery policy, pause | Sensor and vendor behavior varies |
| Data leakage | No sensitive data in first stage, encryption, retention limits, redacted logs | Operational mistakes remain possible |
| Resource exhaustion | Per-task quotas, concurrency caps, rate limits, deadlines | Bugs in native libraries may bypass app-level limits |
| Malicious provider | Verification, reputation, quarantine and audit | Sybil identities and collusion require later controls |

## Required abuse tests

- Reuse an enrollment code.
- Use a revoked token.
- Submit an expired lease.
- Submit the same result twice.
- Submit a result from a different device/attempt.
- Alter the input digest or module version.
- Exceed every configured payload and execution limit.
- Disconnect during execution and reconnect after lease expiry.
- Pause the device while a task is leased/running.
- Return deliberately incorrect output.
- Simulate thermal pressure and low battery.

## Prototype risk posture

The prototype must use synthetic, non-sensitive payloads and test-only credits. It must not accept public customer workloads or move real money. A threat-model review is a release gate before any external pilot.
