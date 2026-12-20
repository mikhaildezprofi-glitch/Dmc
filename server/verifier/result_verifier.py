"""Independent DMC v1 result verifier for the allow-listed SHA-256 module.

This module verifies device signatures and recomputes deterministic output. It
is a prototype library, not an HTTP service or a billing/lease authority.
"""
from __future__ import annotations

import base64
import hashlib
import struct
from typing import Any

from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.exceptions import InvalidSignature

DOMAIN = b"DMC-RESULT-PROOF-V1"
MAX_INPUT_BYTES = 1_048_576
THERMAL_STATES = {"none", "light", "moderate", "severe", "critical", "unknown"}


class VerificationError(ValueError):
    """Raised when a result cannot be safely verified."""


def _require(condition: bool, message: str) -> None:
    if not condition:
        raise VerificationError(message)


def sha256_hex(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def _field(value: Any, name: str, max_bytes: int = 4096) -> bytes:
    _require(isinstance(value, str) and bool(value.strip()), f"{name} must be non-empty")
    encoded = value.encode("utf-8")
    _require(len(encoded) <= max_bytes, f"{name} is too long")
    return struct.pack(">i", len(encoded)) + encoded


def canonical_proof_bytes(payload: dict[str, Any]) -> bytes:
    """Match ResultProofSigner.canonicalBytes() byte-for-byte."""
    for name in ("input_sha256", "output_sha256"):
        value = payload.get(name)
        _require(isinstance(value, str) and len(value) == 64
                 and all(ch in "0123456789abcdef" for ch in value),
                 f"{name} must be lowercase SHA-256 hex")

    duration = payload.get("duration_ms")
    memory = payload.get("peak_memory_mb")
    _require(type(duration) is int and 0 <= duration <= 3_600_000,
             "duration_ms out of range")
    _require(type(memory) is int and 0 <= memory <= 32_768,
             "peak_memory_mb out of range")

    start = payload.get("thermal_status_at_start")
    end = payload.get("thermal_status_at_end")
    _require(start in THERMAL_STATES and end in THERMAL_STATES,
             "invalid thermal status")

    pieces = [DOMAIN, struct.pack(">i", 1)]
    for name in ("key_id", "task_id", "attempt_id", "module_id",
                 "module_version", "input_sha256", "output_sha256"):
        pieces.append(_field(payload.get(name), name))
    pieces.append(struct.pack(">q", duration))
    pieces.append(struct.pack(">i", memory))
    for name in ("worker_runtime_version", "thermal_status_at_start",
                 "thermal_status_at_end"):
        pieces.append(_field(payload.get(name), name))
    return b"".join(pieces)


def _decode_signature(value: str) -> bytes:
    _require(isinstance(value, str) and bool(value), "signature is required")
    _require("=" not in value, "signature must be URL-safe Base64 without padding")
    try:
        raw = base64.urlsafe_b64decode(value + "=" * (-len(value) % 4))
    except Exception as exc:
        raise VerificationError("signature is not valid URL-safe Base64") from exc
    _require(8 <= len(raw) <= 144, "signature length is invalid")
    return raw


def verify_result(*, payload: dict[str, Any], output_bytes: bytes,
                  public_key_spki_base64: str, signature_base64url: str,
                  expected_input_bytes: bytes) -> dict[str, str]:
    """Verify the enrolled P-256 key signature and recompute dmc.cpu.sha256.

    The caller must separately validate device enrollment, task/attempt lease,
    revocation, replay protection, and that expected_input_bytes are the bytes
    actually issued for this task.
    """
    _require(isinstance(expected_input_bytes, bytes), "expected input must be bytes")
    _require(len(expected_input_bytes) <= MAX_INPUT_BYTES, "input exceeds 1 MiB")
    _require(isinstance(output_bytes, bytes) and len(output_bytes) == 64,
             "SHA-256 module output must be exactly 64 ASCII bytes")

    expected_input_hash = sha256_hex(expected_input_bytes)
    _require(payload.get("input_sha256") == expected_input_hash,
             "input digest does not match issued input")
    _require(payload.get("module_id") == "dmc.cpu.sha256", "module is not allow-listed")
    _require(payload.get("module_version") == "1.0.0", "unsupported module version")

    expected_output = expected_input_hash.encode("ascii")
    _require(output_bytes == expected_output, "deterministic module output mismatch")
    expected_output_hash = sha256_hex(expected_output)
    _require(payload.get("output_sha256") == expected_output_hash,
             "output digest does not match received output")

    try:
        der = base64.b64decode(public_key_spki_base64, validate=True)
        public_key = serialization.load_der_public_key(der)
    except Exception as exc:
        raise VerificationError("invalid enrolled SPKI public key") from exc
    _require(isinstance(public_key, ec.EllipticCurvePublicKey)
             and isinstance(public_key.curve, ec.SECP256R1),
             "enrolled key must be EC P-256")

    signed_bytes = canonical_proof_bytes(payload)
    signature = _decode_signature(signature_base64url)
    try:
        public_key.verify(signature, signed_bytes, ec.ECDSA(hashes.SHA256()))
    except InvalidSignature as exc:
        raise VerificationError("device signature is invalid") from exc

    return {
        "status": "verified",
        "input_sha256": expected_input_hash,
        "output_sha256": expected_output_hash,
        "module_id": "dmc.cpu.sha256",
        "module_version": "1.0.0",
    }


def self_test() -> None:
    """Small cross-language and cryptographic smoke test used by CI."""
    import unittest

    class VerifierTests(unittest.TestCase):
        def setUp(self) -> None:
            self.private = ec.generate_private_key(ec.SECP256R1())
            self.public_der = self.private.public_key().public_bytes(
                serialization.Encoding.DER,
                serialization.PublicFormat.SubjectPublicKeyInfo,
            )
            self.input_bytes = b"abc"
            input_hash = sha256_hex(self.input_bytes)
            output = input_hash.encode("ascii")
            self.payload = {
                "key_id": "device-key-01",
                "task_id": "task_00000000000001",
                "attempt_id": "attempt_000000000001",
                "module_id": "dmc.cpu.sha256",
                "module_version": "1.0.0",
                "input_sha256": input_hash,
                "output_sha256": sha256_hex(output),
                "duration_ms": 120,
                "peak_memory_mb": 32,
                "worker_runtime_version": "0.1.0",
                "thermal_status_at_start": "none",
                "thermal_status_at_end": "light",
            }
            self.output = output

        def signed(self, payload: dict[str, Any] | None = None) -> str:
            message = canonical_proof_bytes(payload or self.payload)
            signature = self.private.sign(message, ec.ECDSA(hashes.SHA256()))
            return base64.urlsafe_b64encode(signature).decode("ascii").rstrip("=")

        def test_golden_vector_matches_android(self) -> None:
            sample = {
                "key_id": "device-key-01",
                "task_id": "task_00000000000001",
                "attempt_id": "attempt_000000000001",
                "module_id": "dmc.cpu.sha256",
                "module_version": "1.0.0",
                "input_sha256": "b" * 64,
                "output_sha256": "c" * 64,
                "duration_ms": 120,
                "peak_memory_mb": 32,
                "worker_runtime_version": "0.1.0",
                "thermal_status_at_start": "none",
                "thermal_status_at_end": "light",
            }
            self.assertEqual(len(canonical_proof_bytes(sample)), 288)
            self.assertEqual(
                sha256_hex(canonical_proof_bytes(sample)),
                "c9d3c3c5f24d9ea43dd20c3f21ff314159992898f0fe74c481eca347819eb6bd",
            )

        def test_valid_signature_and_recomputation(self) -> None:
            result = verify_result(
                payload=self.payload, output_bytes=self.output,
                public_key_spki_base64=base64.b64encode(self.public_der).decode("ascii"),
                signature_base64url=self.signed(),
                expected_input_bytes=self.input_bytes,
            )
            self.assertEqual(result["status"], "verified")

        def test_rejects_modified_payload(self) -> None:
            changed = dict(self.payload)
            changed["duration_ms"] = 121
            with self.assertRaises(VerificationError):
                verify_result(
                    payload=changed, output_bytes=self.output,
                    public_key_spki_base64=base64.b64encode(self.public_der).decode("ascii"),
                    signature_base64url=self.signed(),
                    expected_input_bytes=self.input_bytes,
                )

        def test_rejects_wrong_output(self) -> None:
            with self.assertRaises(VerificationError):
                verify_result(
                    payload=self.payload, output_bytes=b"0" * 64,
                    public_key_spki_base64=base64.b64encode(self.public_der).decode("ascii"),
                    signature_base64url=self.signed(),
                    expected_input_bytes=self.input_bytes,
                )

        def test_rejects_wrong_curve(self) -> None:
            wrong_key = ec.generate_private_key(ec.SECP384R1())
            der = wrong_key.public_key().public_bytes(
                serialization.Encoding.DER,
                serialization.PublicFormat.SubjectPublicKeyInfo,
            )
            with self.assertRaises(VerificationError):
                verify_result(
                    payload=self.payload, output_bytes=self.output,
                    public_key_spki_base64=base64.b64encode(der).decode("ascii"),
                    signature_base64url=self.signed(),
                    expected_input_bytes=self.input_bytes,
                )

    suite = unittest.defaultTestLoader.loadTestsFromTestCase(VerifierTests)
    result = unittest.TextTestRunner(verbosity=2).run(suite)
    if not result.wasSuccessful():
        raise SystemExit(1)


if __name__ == "__main__":
    self_test()
