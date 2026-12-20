#!/usr/bin/env python3
"""Validate DMC JSON Schemas, OpenAPI document and protocol test vectors."""

from __future__ import annotations

import json
import sys
from pathlib import Path

import yaml
from jsonschema import Draft202012Validator, FormatChecker
from openapi_spec_validator import validate

ROOT = Path(__file__).resolve().parents[1]
SCHEMAS = ROOT / "schemas"
OPENAPI = ROOT / "openapi" / "dmc-control-api-v1.yaml"


def load_json(path: Path) -> dict:
    with path.open("r", encoding="utf-8") as handle:
        return json.load(handle)


def validate_schema_file(path: Path) -> dict:
    schema = load_json(path)
    Draft202012Validator.check_schema(schema)
    print(f"OK schema structure: {path.relative_to(ROOT)}")
    return schema


def assert_valid(validator: Draft202012Validator, value: dict, label: str) -> None:
    errors = sorted(validator.iter_errors(value), key=lambda error: list(error.path))
    if errors:
        details = "; ".join(
            f"{'/'.join(map(str, error.path)) or '<root>'}: {error.message}"
            for error in errors
        )
        raise AssertionError(f"{label} unexpectedly invalid: {details}")


def assert_invalid(validator: Draft202012Validator, value: dict, label: str) -> None:
    if validator.is_valid(value):
        raise AssertionError(f"{label} unexpectedly passed validation")


def task_vector() -> dict:
    return {
        "protocol_version": 1,
        "task_id": "task_00000000000001",
        "attempt_id": "attempt_000000000001",
        "module_id": "dmc.cpu.sha256",
        "module_version": "1.0.0",
        "module_digest": "a" * 64,
        "input_sha256": "b" * 64,
        "requirements": {
            "runtime": "dmc-cpu-v1",
            "min_memory_mb": 128,
            "min_cpu_cores": 1,
            "accelerator": "none"
        },
        "limits": {
            "max_wall_time_seconds": 30,
            "max_memory_mb": 256,
            "max_input_bytes": 4096,
            "max_output_bytes": 4096
        },
        "issued_at": "2026-12-20T10:00:00Z",
        "lease_expires_at": "2026-12-20T10:02:00Z",
        "nonce": "0123456789abcdefghijkl"
    }


def result_vector() -> dict:
    return {
        "protocol_version": 1,
        "task_id": "task_00000000000001",
        "attempt_id": "attempt_000000000001",
        "module_id": "dmc.cpu.sha256",
        "module_version": "1.0.0",
        "input_sha256": "b" * 64,
        "output_sha256": "c" * 64,
        "output_inline_base64": "aGVsbG8=",
        "execution": {
            "duration_ms": 12,
            "peak_memory_mb": 32,
            "worker_runtime_version": "0.1.0",
            "thermal_status_at_start": "none",
            "thermal_status_at_end": "light"
        },
        "worker_proof": {
            "key_id": "device-key-01",
            "signature": "c2lnbmF0dXJlLWJ5dGVz"
        }
    }


def main() -> int:
    task_schema = validate_schema_file(SCHEMAS / "task-v1.schema.json")
    result_schema = validate_schema_file(SCHEMAS / "result-v1.schema.json")

    task_validator = Draft202012Validator(task_schema, format_checker=FormatChecker())
    result_validator = Draft202012Validator(result_schema, format_checker=FormatChecker())

    task = task_vector()
    assert_valid(task_validator, task, "valid task vector")

    bad_task = dict(task)
    bad_task["module_digest"] = "not-a-sha256"
    assert_invalid(task_validator, bad_task, "task with malformed module digest")

    bad_task = dict(task)
    bad_task["protocol_version"] = 2
    assert_invalid(task_validator, bad_task, "unsupported task protocol")

    result = result_vector()
    assert_valid(result_validator, result, "valid result vector")

    bad_result = dict(result)
    bad_result["output_sha256"] = "xyz"
    assert_invalid(result_validator, bad_result, "result with malformed output digest")

    bad_result = dict(result)
    bad_result["output_ref"] = "object://also-present"
    assert_invalid(result_validator, bad_result, "result with two output representations")

    with OPENAPI.open("r", encoding="utf-8") as handle:
        openapi = yaml.safe_load(handle)
    validate(openapi, base_uri=OPENAPI.as_uri())
    print(f"OK OpenAPI document: {OPENAPI.relative_to(ROOT)}")

    print("PASS: all DMC contract checks completed")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except Exception as exc:  # CI must report a concise, actionable failure.
        print(f"FAIL: {exc}", file=sys.stderr)
        raise SystemExit(1)
