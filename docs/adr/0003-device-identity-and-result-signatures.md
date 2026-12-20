# ADR 0003: Device-scoped identity and signed result submissions

- Status: accepted for prototype design; platform compatibility test required
- Date: 2026-12-20

## Context

A worker result must be attributable to an enrolled device and protected against simple replay or impersonation. A bearer token alone does not provide a durable proof that a result was produced by the enrolled app instance.

## Decision

- Generate a per-device signing key pair in Android Keystore during enrollment.
- Register the public key and key ID with the control plane.
- Use a revocable device-scoped bearer token for API authorization.
- Sign a versioned, deterministic result proof that binds task, attempt, module, input/output digests, execution metadata and server nonce.
- Verify signature and lease state server-side.
- Treat signatures as identity/replay controls, not proof of correct computation.
- Initial algorithm candidate is ECDSA P-256 with SHA-256; test target-device and minimum-API support before locking implementation.

## Consequences

The server needs device-key registration, rotation and revocation state. Result proof encoding must be specified byte-for-byte. If Keystore support fails, enrollment must fail safely rather than downgrading cryptography.
