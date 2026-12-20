# Built-in CPU module: dmc.cpu.sha256

Status: first deterministic Android-side module, prototype only.

- Module ID: `dmc.cpu.sha256`
- Version: `1.0.0`
- Runtime: `dmc-cpu-v1`
- Input: exact raw bytes, maximum 1 MiB.
- Output: 64 lowercase ASCII hexadecimal bytes representing SHA-256(input).
- Output digest: SHA-256 of those exact 64 output bytes.
- No customer code, scripts, binaries, network access, or dynamic module loading is involved.

The worker requires the task's expected `input_sha256` to be valid lowercase SHA-256 and to match the received bytes before returning a result. Inputs larger than 1 MiB are rejected even though the general protocol envelope permits larger limits; the worker must reject a task whose requested input limit exceeds this module's capability.

## Verification

The control plane can independently compute SHA-256(input), compare the 64-byte output with the expected lowercase hex digest, and compute SHA-256(output). A valid worker signature only authenticates the submitted fields; it does not replace recomputation.

The Android unit tests cover the empty input and `abc` known vectors, output bytes and output digest, malformed/mismatched input digests, and the 1 MiB boundary.

## Prototype limitations

This module is a correctness and end-to-end protocol primitive, not yet a commercially useful workload. It does not fetch task payloads, create result-proof signatures, or submit results. Those are separate worker integration steps.
