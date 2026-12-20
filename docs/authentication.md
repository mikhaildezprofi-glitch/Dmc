# DMC Device Authentication and Result Proof

Status: prototype design. Cryptographic choices must be tested on the minimum supported Android version before implementation.

## Device identity

During enrollment, the Android app generates a device signing key pair in Android Keystore. The private key is non-exportable where the platform supports it. The public key is registered against the new device record. The server assigns a key ID.

Initial algorithm candidate: ECDSA over NIST P-256 with SHA-256, using Android Keystore EC keys. The implementation must verify provider support on the target S23 FE and selected minimum Android API. Do not silently fall back to an unsigned result or a weaker algorithm. If platform support is insufficient, fail enrollment with a clear compatibility error.

## Enrollment sequence

1. Owner creates a one-time enrollment code in the account control surface.
2. Worker generates its signing key pair locally.
3. Worker submits the code, public key, app version and capability profile over TLS.
4. Server validates and atomically consumes the code, stores the public key and returns a device ID plus a scoped access token.
5. Worker stores the token using Android Keystore-backed encryption and never writes it to logs.
6. Server binds the public key and token to the device record. Both can be revoked.

The enrollment code is not a permanent device credential. It is single-use, short-lived and rate-limited.

## Request authentication

The device bearer token authenticates API access. Sensitive operations also bind to device identity and current server-side state. Tokens are opaque, scoped, revocable and rotated. The server stores a verifier rather than a recoverable plaintext token where practical.

## Result proof

The worker signs a deterministic byte sequence containing:
- protocol version;
- task ID;
- attempt ID;
- module ID and version;
- input digest;
- output digest;
- execution duration;
- worker runtime version;
- server-issued nonce.

The encoding must be unambiguous and versioned. Prototype implementation should use a fixed field order and UTF-8 length-prefixed fields; do not sign arbitrary JSON serialization whose key order or number formatting can vary.

The result envelope carries `key_id` and a base64url-encoded signature. The server retrieves the registered public key, reconstructs the exact signing bytes, verifies the signature and independently validates lease ownership, expiry, nonce, module digest and output digest.

## Replay and key rotation

- Nonces are unique per attempt and expire with the lease.
- Attempt IDs are single-use for acceptance.
- Old key IDs are rejected after revocation or rotation.
- Rotation requires proof by the existing key or an owner-authorized recovery flow.
- A valid signature proves possession of the device key, not correctness of the computation. Workload verification remains mandatory.

## Privacy and operational rules

Do not collect hardware serial numbers, IMEI, advertising IDs, contacts, location or unrelated installed-app information. Use a random DMC device ID. Never include tokens, enrollment codes, private keys or raw sensitive payloads in telemetry.
