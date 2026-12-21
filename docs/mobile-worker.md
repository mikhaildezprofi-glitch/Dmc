# Android Mobile Worker

Status: first implementation target is the Samsung Galaxy S23 FE; no desktop node is in scope yet.

## Responsibilities

1. Enroll a device with explicit owner consent.
2. Report a bounded hardware/software capability profile.
3. Receive a lease for a compatible approved task.
4. Verify task/module metadata and input digest.
5. Execute within owner-configured and server-issued limits.
6. Submit output digest, result and measured execution metadata.
7. Stop safely on pause, revoke, thermal pressure, low battery or policy violation.

## Capability profile

Report only what is needed for scheduling: Android API level, app/runtime version, ABI, CPU core count and supported instruction/runtime features, memory class and current available memory, accelerator availability through supported public APIs, storage headroom, network class and benchmark version. Do not claim an NPU/GPU capability until a real device test confirms that the chosen runtime can use it.

## Owner policy

Initial controls:
- Wi-Fi only.
- Charging only (default on).
- Minimum battery threshold.
- Maximum temperature/thermal status.
- Maximum CPU utilization.
- Maximum concurrent jobs (initially one). The server enforces this limit on active leases, defaults to one, and clamps the configured value to the reported CPU slot count and a hard maximum of four.
- Allowed workload classes.
- Manual pause and revoke.

Defaults must favor device safety over throughput.

## Android lifecycle

Android background execution is constrained. Use WorkManager for deferrable work and a foreground service only when the work is user-visible and platform policy permits it. Do not promise continuous availability or attempt to bypass OS power/thermal controls. Reconcile leases after process death and discard expired work safely.

## First device validation

On the S23 FE, record device/OS/runtime details, idle and loaded temperature, battery drain, sustained CPU throughput, memory use, network interruption behavior, pause/resume correctness and thermal throttling. Run short tests first, then progressively longer tests with cooling intervals.

## Acceptance criteria

- Enrollment and revocation work.
- Device can pause immediately.
- Invalid/expired leases are rejected.
- Task input and module digests are verified.
- Resource limits are enforced.
- App survives process death without duplicate payment or stale completion.
- Thermal/battery policies stop or throttle execution.
- No root, ADB or desktop dependency at runtime.
