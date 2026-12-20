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


## Device recovery after reinstall

A device enrollment response includes a high-entropy `recovery_code`. The server stores only its SHA-256 hash. The code is displayed once and must be stored outside the app.

For devices enrolled before recovery support, an authenticated device can call `POST /v1/devices/recovery/rotate` to issue its first recovery code. The endpoint replaces any previous recovery code and returns the new code once.

After reinstall, the app generates a fresh P-256 Android Keystore key and sends the recovery code plus the new public key to `POST /v1/devices/recover`. The server atomically rotates the device key, bearer-token hash, and recovery-code hash while retaining the original `device_id`. The old token and recovery code stop working. A recovery code is single-use; every successful recovery returns a replacement code.

The recovery code is a bearer credential. Anyone who obtains it can take over the device identity. Never store it in the app's ordinary preferences, logs, source code, or chat history. Store it in a password manager or another secure location. Losing both the app installation and the recovery code means the device cannot be recovered automatically.
