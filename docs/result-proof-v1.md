# DMC Worker Result Proof v1

Status: prototype signing format. The server verifier must use this exact encoding before result signatures are accepted.

## Purpose and limits

The worker signs the result identity, task/attempt binding, module identity, input/output digests and execution summary with its device-scoped ECDSA P-256 key in Android Keystore. The private key is never exported.

This proves that a holder of the enrolled device key signed these fields. It does **not** prove the computation was correct or that the device is uncompromised. The control plane must still validate the lease and independently recompute deterministic tasks.

## Signature algorithm

- Key: EC P-256 (secp256r1), Android Keystore.
- Signature: SHA256withECDSA.
- Wire encoding: URL-safe Base64 without padding or line breaks.
- Public key: Base64 X.509 SubjectPublicKeyInfo DER, registered at enrollment.

## Canonical signed bytes

The signed message is binary and domain-separated to avoid JSON key ordering, whitespace and delimiter ambiguity.

1. UTF-8 bytes of `DMC-RESULT-PROOF-V1`.
2. Protocol version as signed 32-bit big-endian integer (currently 1).
3. Each of these strings in this exact order, each encoded as a signed 32-bit big-endian byte length followed by UTF-8 bytes:
   - key_id
   - task_id
   - attempt_id
   - module_id
   - module_version
   - input_sha256
   - output_sha256
4. Execution duration as signed 64-bit big-endian integer (milliseconds).
5. Peak memory as signed 32-bit big-endian integer (MiB).
6. Each of these strings, again length-prefixed UTF-8:
   - worker_runtime_version
   - thermal_status_at_start
   - thermal_status_at_end

The signature is over the complete byte sequence above using SHA256withECDSA. All fields must pass schema and semantic bounds before encoding. The key_id is included to prevent proof/key substitution.

## Verification requirements

The server must:
- resolve key_id to the active enrolled device public key;
- require the task, attempt and lease to belong to that device;
- reject expired, revoked, duplicate or stale attempts;
- reconstruct the exact canonical bytes and verify ECDSA;
- compare input digest with the issued task and output digest with received output bytes;
- independently recompute the allow-listed deterministic module for the initial SHA-256 workload;
- accept a result for verification separately from marking it billable.

## Initial module: dmc.cpu.sha256

Input is a bounded opaque byte sequence. Output is the lowercase hexadecimal SHA-256 digest of the exact input bytes. The server computes the expected digest independently. No arbitrary code or customer-provided executable is involved.
