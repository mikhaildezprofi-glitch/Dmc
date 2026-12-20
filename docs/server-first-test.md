# DMC server deployment and first end-to-end test

The DMC test control plane is deployed and responding.

- Worker: https://dmc-control-plane.holy-sound-de98.workers.dev
- Health: https://dmc-control-plane.holy-sound-de98.workers.dev/health
- D1 database: `dmc-control-plane` (APAC)
- Database schema: applied
- Test mode: enabled; enrollment queues one synthetic SHA-256 task.

## First Android connection

1. Install the DMC Worker 0.2.0 APK.
2. Open `Подключить DMC-сервер / сквозной тест`.
3. Enter the Worker URL above.
4. Enter the one-time enrollment code supplied separately in the ChatGPT conversation.
5. Tap `Проверить сервер`, then `Зарегистрировать это устройство`.
6. Connect the phone to Wi-Fi and charging, keep battery at or above 40%, and make sure the device is cool.
7. Tap `Отправить heartbeat`, then `Получить, выполнить и отправить серверное задание`.

The app stores the device-scoped token encrypted with AES-GCM using an Android Keystore key. The private signing key never leaves Android Keystore.

## Server-side verification

On enrollment, the server issues a device ID, key ID and scoped bearer token. In test mode it queues a synthetic input. The phone leases the task, runs the allow-listed `dmc.cpu.sha256@1.0.0` module, signs the result with its P-256 device key and submits the result. The Worker independently recomputes the expected output and verifies the signature before marking the task `verified`.

The D1 database can be inspected for device liveness and task state. A successful server response with `verification_state=verified` is not a payment event.

## Re-deployment and admin operations

The Worker is deployed on Cloudflare Workers and uses D1. For GitHub Actions redeployment, add repository Actions secrets `CLOUDFLARE_API_TOKEN` (Workers Scripts + D1 edit permissions) and `CLOUDFLARE_ACCOUNT_ID`. The current one-time enrollment code was inserted directly into D1; it is not stored in this repository.

The admin routes are disabled until a dedicated `DMC_ADMIN_TOKEN` secret is configured on the Worker. Set it in Cloudflare Worker Settings -> Variables and Secrets as a secret. Do not reuse credentials from other projects.

## Test-only limitations

- One Worker and one D1 database; no billing, payouts, customer payloads or production SLA.
- Test mode is enabled only for this synthetic integration test. Disable it before any real workload.
- Lease recovery, fairness, device revocation UX, schema validation, abuse controls and durable task retry remain incomplete.
