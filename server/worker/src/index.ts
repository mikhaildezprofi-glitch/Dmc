export interface Env {
  DB: D1Database;
  DMC_ADMIN_TOKEN?: string;
  DEVICE_TOKEN_TTL_DAYS?: string;
  TEST_MODE?: string;
}

const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" }
});
const now = () => new Date().toISOString();
const randomId = (prefix: string, bytes = 18) => prefix + "_" + b64url(crypto.getRandomValues(new Uint8Array(bytes)));
function b64url(bytes: Uint8Array): string {
  let s = ""; for (const b of bytes) s += String.fromCharCode(b);
  return btoa(s).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/g, "");
}
function fromB64(s: string): Uint8Array {
  const normalized = s.replace(/-/g, "+").replace(/_/g, "/");
  const raw = atob(normalized + "=".repeat((4 - normalized.length % 4) % 4));
  return Uint8Array.from(raw, c => c.charCodeAt(0));
}
async function sha(bytes: Uint8Array): Promise<string> {
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", bytes));
  return [...digest].map(x => x.toString(16).padStart(2, "0")).join("");
}
async function hashText(s: string): Promise<string> { return sha(new TextEncoder().encode(s)); }
class ApiError extends Error {
  constructor(readonly code: string, readonly status: number, message: string) {
    super(message);
  }
}
async function readJson(req: Request): Promise<any> {
  const maxBytes = 1_500_000;
  const declaredLength = Number(req.headers.get("content-length") || "0");
  if (Number.isFinite(declaredLength) && declaredLength > maxBytes) {
    throw new ApiError("PAYLOAD_TOO_LARGE", 413, "JSON request body exceeds the 1.5 MB limit");
  }
  const contentType = (req.headers.get("content-type") || "").split(";")[0].trim().toLowerCase();
  if (contentType !== "application/json") {
    throw new ApiError("UNSUPPORTED_MEDIA_TYPE", 415, "Content-Type must be application/json");
  }
  const reader = req.body?.getReader();
  if (!reader) throw new ApiError("INVALID_JSON", 400, "A JSON request body is required");
  const chunks: Uint8Array[] = [];
  let total = 0;
  try {
    while (true) {
      const part = await reader.read();
      if (part.done) break;
      total += part.value.byteLength;
      if (total > maxBytes) {
        try { await reader.cancel(); } catch {}
        throw new ApiError("PAYLOAD_TOO_LARGE", 413, "JSON request body exceeds the 1.5 MB limit");
      }
      chunks.push(part.value);
    }
  } catch (error) {
    try { await reader.cancel(); } catch {}
    throw error;
  }
  const bytes = new Uint8Array(total);
  let offset = 0;
  for (const chunk of chunks) { bytes.set(chunk, offset); offset += chunk.byteLength; }
  try {
    return JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(bytes));
  } catch {
    throw new ApiError("INVALID_JSON", 400, "Request body is not valid UTF-8 JSON");
  }
}
function fail(code: string, message: string, status: number, retryable = false) {
  return json({ error: { code, message, retryable, request_id: randomId("req", 8) } }, status);
}
function validateHeartbeat(body: any): string | null {
  if (!body || typeof body !== "object" || Array.isArray(body)) return "INVALID_TELEMETRY";
  if (typeof body.app_version !== "string" || body.app_version.length > 32) return "INVALID_APP_VERSION";
  if (typeof body.worker_state !== "string" || body.worker_state.length > 64) return "INVALID_WORKER_STATE";
  if (body.capability_profile_version !== "1") return "INVALID_CAPABILITY_PROFILE";
  const resources = body.available_resources;
  if (!resources || !Number.isInteger(resources.memory_mb) || resources.memory_mb < 0 || resources.memory_mb > 1048576 ||
      !Number.isInteger(resources.cpu_slots) || resources.cpu_slots < 0 || resources.cpu_slots > 64) return "INVALID_RESOURCES";
  if (!["none", "light", "moderate", "severe", "critical", "unknown"].includes(body.thermal_status)) return "INVALID_THERMAL_STATUS";
  if (!Number.isInteger(body.battery_percent) || body.battery_percent < 0 || body.battery_percent > 100) return "INVALID_BATTERY";
  if (typeof body.charging !== "boolean") return "INVALID_CHARGING_STATE";
  if (!["wifi", "cellular", "offline", "unknown"].includes(body.network_class)) return "INVALID_NETWORK_CLASS";
  if (typeof body.observed_at !== "string" || !Number.isFinite(Date.parse(body.observed_at)) ||
      Date.parse(body.observed_at) > Date.now() + 5 * 60 * 1000) return "INVALID_OBSERVED_AT";
  return null;
}
async function admin(req: Request, env: Env): Promise<boolean> {
  const supplied = (req.headers.get("authorization") || "").replace(/^Bearer\s+/i, "");
  return !!env.DMC_ADMIN_TOKEN && supplied.length > 0 &&
    await hashText(supplied) === await hashText(env.DMC_ADMIN_TOKEN);
}
async function device(req: Request, env: Env) {
  const token = (req.headers.get("authorization") || "").replace(/^Bearer\s+/i, "");
  if (!token) return null;
  const tokenHash = await hashText(token);
  return await env.DB.prepare("SELECT device_id, key_id, public_key_b64, status, token_expires_at, last_seen, telemetry_json, owner_policy_json FROM devices WHERE token_hash = ?")
    .bind(tokenHash).first<any>();
}
function derToRaw(der: Uint8Array): Uint8Array {
  if (der.length < 8 || der[0] !== 0x30) throw new Error("BAD_SIGNATURE");
  let p = 2;
  if (der[1] & 0x80) p += (der[1] & 0x7f);
  if (der[p++] !== 0x02) throw new Error("BAD_SIGNATURE");
  const rLen = der[p++]; let r = der.slice(p, p + rLen); p += rLen;
  if (der[p++] !== 0x02) throw new Error("BAD_SIGNATURE");
  const sLen = der[p++]; let s = der.slice(p, p + sLen);
  const trim = (v: Uint8Array) => v[0] === 0 ? v.slice(1) : v;
  r = trim(r); s = trim(s);
  const out = new Uint8Array(64);
  out.set(r.slice(Math.max(0, r.length - 32)), 32 - Math.min(32, r.length));
  out.set(s.slice(Math.max(0, s.length - 32)), 64 - Math.min(32, s.length));
  return out;
}
function canonicalProof(p: any): Uint8Array {
  const chunks: Uint8Array[] = [];
  const enc = new TextEncoder();
  const push32 = (n: number) => { const b = new Uint8Array(4); new DataView(b.buffer).setInt32(0, n, false); chunks.push(b); };
  const push64 = (n: number) => { const b = new Uint8Array(8); new DataView(b.buffer).setBigInt64(0, BigInt(n), false); chunks.push(b); };
  const field = (s: string) => { const b = enc.encode(s); push32(b.length); chunks.push(b); };
  chunks.push(enc.encode("DMC-RESULT-PROOF-V1")); push32(1);
  ["key_id","task_id","attempt_id","module_id","module_version","input_sha256","output_sha256"].forEach(k => field(p[k]));
  push64(p.duration_ms); push32(p.peak_memory_mb);
  ["worker_runtime_version","thermal_status_at_start","thermal_status_at_end"].forEach(k => field(p[k]));
  const size = chunks.reduce((n, b) => n + b.length, 0);
  const out = new Uint8Array(size); let off = 0;
  for (const b of chunks) { out.set(b, off); off += b.length; }
  return out;
}
async function verifyResult(dev: any, task: any, body: any): Promise<boolean> {
  const p = {
    key_id: body.worker_proof?.key_id, task_id: body.task_id, attempt_id: body.attempt_id,
    module_id: body.module_id, module_version: body.module_version,
    input_sha256: body.input_sha256, output_sha256: body.output_sha256,
    duration_ms: body.execution?.duration_ms, peak_memory_mb: body.execution?.peak_memory_mb,
    worker_runtime_version: body.execution?.worker_runtime_version,
    thermal_status_at_start: body.execution?.thermal_status_at_start || "unknown",
    thermal_status_at_end: body.execution?.thermal_status_at_end || "unknown"
  };
  const thermalStates = ["none", "light", "moderate", "severe", "critical", "unknown"];
  if (body.protocol_version !== 1 || !body.execution || !body.worker_proof ||
      typeof body.worker_proof.signature !== "string" || body.worker_proof.signature.length > 2048 ||
      typeof p.worker_runtime_version !== "string" || p.worker_runtime_version.length < 1 ||
      p.worker_runtime_version.length > 64 ||
      !thermalStates.includes(p.thermal_status_at_start) || !thermalStates.includes(p.thermal_status_at_end) ||
      p.key_id !== dev.key_id || p.task_id !== task.task_id || p.attempt_id !== task.attempt_id ||
      p.module_id !== task.module_id || p.module_version !== task.module_version ||
      p.module_id !== "dmc.cpu.sha256" || p.module_version !== "1.0.0" ||
      !/^[a-f0-9]{64}$/.test(p.input_sha256) || !/^[a-f0-9]{64}$/.test(p.output_sha256) ||
      !Number.isInteger(p.duration_ms) || p.duration_ms < 0 || p.duration_ms > 3600000 ||
      !Number.isInteger(p.peak_memory_mb) || p.peak_memory_mb < 0 || p.peak_memory_mb > 32768 ||
      typeof body.output_inline_base64 !== "string" || body.output_inline_base64.length > 128) return false;
  if (task.module_digest !== await hashText("dmc.cpu.sha256@1.0.0")) return false;
  const input = fromB64(task.input_b64);
  const maxInput = Number(JSON.parse(task.limits_json || "{}").max_input_bytes || 1048576);
  const maxOutput = Number(JSON.parse(task.limits_json || "{}").max_output_bytes || 64);
  if (input.length > Math.min(1048576, maxInput) || 64 > maxOutput) return false;
  const inputHash = await sha(input);
  if (inputHash !== task.input_sha256 || p.input_sha256 !== inputHash) return false;
  const output = fromB64(body.output_inline_base64);
  if (output.length !== 64 || await sha(output) !== p.output_sha256 ||
      new TextDecoder().decode(output) !== inputHash) return false;
  const publicKey = await crypto.subtle.importKey("spki", fromB64(dev.public_key_b64),
    { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
  return await crypto.subtle.verify({ name: "ECDSA", hash: "SHA-256" }, publicKey,
    derToRaw(fromB64(body.worker_proof.signature)), canonicalProof(p));
}

export default {
  async fetch(req: Request, env: Env): Promise<Response> {
    try {
    const url = new URL(req.url), path = url.pathname, method = req.method;
    if (method === "GET" && path === "/health") return json({ status: "ok", service: "dmc-control-plane", api_version: 1, server_time: now() });
    if (method === "POST" && path === "/v1/admin/enrollment-codes") {
      if (!await admin(req, env)) return fail("UNAUTHORIZED", "Admin credential required", 401);
      const body = await readJson(req).catch(() => ({}));
      const code = randomId("dmc-enroll", 24), expires = new Date(Date.now() + Math.min(86400, Math.max(300, Number(body.ttl_seconds) || 3600)) * 1000).toISOString();
      await env.DB.prepare("INSERT INTO enrollment_codes(code_hash, expires_at, created_at) VALUES(?,?,?)")
        .bind(await hashText(code), expires, now()).run();
      return json({ enrollment_code: code, expires_at: expires }, 201);
    }
    if (method === "POST" && path === "/v1/admin/test-tasks") {
      if (!await admin(req, env)) return fail("UNAUTHORIZED", "Admin credential required", 401);
      const body = await readJson(req);
      const input = new TextEncoder().encode(String(body.input_text ?? "DMC server-to-phone integration test"));
      if (input.length > 1024) return fail("INPUT_TOO_LARGE", "Test input must be at most 1024 bytes", 413);
      const taskId = randomId("task"), digest = await sha(input), issued = now();
      const attemptPlaceholder = null;
      await env.DB.prepare(`INSERT INTO tasks(task_id,status,input_b64,input_sha256,module_id,module_version,module_digest,requirements_json,limits_json,issued_at)
        VALUES(?,'queued',?,?, 'dmc.cpu.sha256','1.0.0',? ,?,?,?)`)
        .bind(taskId, btoa(String.fromCharCode(...input)), digest, await hashText("dmc.cpu.sha256@1.0.0"),
          JSON.stringify({ runtime: "dmc-cpu-v1", min_memory_mb: 64 }),
          JSON.stringify({ max_wall_time_seconds: 60, max_memory_mb: 128, max_input_bytes: 1024, max_output_bytes: 64 }), issued).run();
      return json({ task_id: taskId, status: "queued", input_sha256: digest }, 201);
    }
    if (method === "POST" && path === "/v1/devices/enroll") {
      const body = await readJson(req);
      if (typeof body.enrollment_code !== "string" || typeof body.device_public_key_spki_base64 !== "string") return fail("INVALID_REQUEST", "Enrollment code and public key are required", 400);
      let key: CryptoKey;
      try { key = await crypto.subtle.importKey("spki", fromB64(body.device_public_key_spki_base64), { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]); }
      catch { return fail("INVALID_PUBLIC_KEY", "Public key must be a valid P-256 SPKI key", 400); }
      void key;
      const codeHash = await hashText(body.enrollment_code);
      const code = await env.DB.prepare("SELECT code_hash, expires_at, used_at FROM enrollment_codes WHERE code_hash=?").bind(codeHash).first<any>();
      if (!code || code.used_at || code.expires_at <= now()) return fail("ENROLLMENT_CODE_INVALID", "Enrollment code is invalid, expired or already used", 410);
      const claim = await env.DB.prepare("UPDATE enrollment_codes SET used_at=? WHERE code_hash=? AND used_at IS NULL AND expires_at>?").bind(now(), codeHash, now()).run();
      if (!claim.meta.changes) return fail("ENROLLMENT_CODE_USED", "Enrollment code was already consumed", 409);
      const deviceId = randomId("dev"), keyId = randomId("key"), token = randomId("dmc", 32);
      const recoveryCode = randomId("dmc-recover", 32);
      const recoveryHash = await hashText(recoveryCode);
      const ttlDays = Math.min(365, Math.max(1, Number(env.DEVICE_TOKEN_TTL_DAYS) || 30));
      const expires = new Date(Date.now() + ttlDays * 86400000).toISOString();
      await env.DB.prepare(`INSERT INTO devices(device_id,key_id,public_key_b64,token_hash,status,created_at,token_expires_at,owner_policy_json,recovery_code_hash)
        VALUES(?,?,?,?, 'active',?,?,?,?)`).bind(deviceId,keyId,body.device_public_key_spki_base64,await hashText(token),now(),expires,JSON.stringify(body.owner_policy || {}),recoveryHash).run();
      if (env.TEST_MODE === "true") {
        const input = new TextEncoder().encode("DMC server-to-phone integration test");
        await env.DB.prepare(`INSERT INTO tasks(task_id,status,input_b64,input_sha256,module_id,module_version,module_digest,requirements_json,limits_json,issued_at)
          VALUES(?,'queued',?,?, 'dmc.cpu.sha256','1.0.0',? ,?,?,?)`)
          .bind(randomId("task"),btoa(String.fromCharCode(...input)),await sha(input),await hashText("dmc.cpu.sha256@1.0.0"),
            JSON.stringify({runtime:"dmc-cpu-v1",min_memory_mb:64}),
            JSON.stringify({max_wall_time_seconds:60,max_memory_mb:128,max_input_bytes:1024,max_output_bytes:64}),now()).run();
      }
      return json({ device_id: deviceId, key_id: keyId, access_token: token, token_expires_at: expires,
        recovery_code: recoveryCode, recovery_code_notice: "Store this code outside the app. It is shown once and rotated after every recovery.",
        server_time: now() }, 201);
    }
    if (method === "POST" && path === "/v1/devices/recover") {
      const body = await readJson(req);
      if (typeof body.recovery_code !== "string" || typeof body.device_public_key_spki_base64 !== "string")
        return fail("INVALID_REQUEST", "Recovery code and new public key are required", 400);
      if (body.recovery_code.length > 160 || body.device_public_key_spki_base64.length > 2048)
        return fail("INVALID_REQUEST", "Recovery request exceeds allowed size", 400);
      try {
        await crypto.subtle.importKey("spki", fromB64(body.device_public_key_spki_base64),
          { name: "ECDSA", namedCurve: "P-256" }, false, ["verify"]);
      } catch { return fail("INVALID_PUBLIC_KEY", "A valid P-256 SPKI public key is required", 400); }
      const oldHash = await hashText(body.recovery_code);
      const row = await env.DB.prepare("SELECT device_id, status FROM devices WHERE recovery_code_hash=?")
        .bind(oldHash).first<any>();
      if (!row || row.status === "revoked") return fail("RECOVERY_CODE_INVALID", "Recovery code is invalid or revoked", 401);
      const keyId = randomId("key"), token = randomId("dmc", 32), recoveryCode = randomId("dmc-recover", 32);
      const recoveryHash = await hashText(recoveryCode);
      const ttlDays = Math.min(365, Math.max(1, Number(env.DEVICE_TOKEN_TTL_DAYS) || 30));
      const expires = new Date(Date.now() + ttlDays * 86400000).toISOString();
      const rotated = await env.DB.prepare(`UPDATE devices SET key_id=?, public_key_b64=?, token_hash=?,
        token_expires_at=?, recovery_code_hash=?, status='active'
        WHERE device_id=? AND recovery_code_hash=? AND status IN ('active','paused')`)
        .bind(keyId, body.device_public_key_spki_base64, await hashText(token), expires, recoveryHash, row.device_id, oldHash).run();
      if (!rotated.meta.changes) return fail("RECOVERY_CODE_ALREADY_USED", "Recovery code was already used. Use the latest recovery code.", 409);
      return json({ device_id: row.device_id, key_id: keyId, access_token: token, token_expires_at: expires,
        recovery_code: recoveryCode, recovery_code_notice: "This new recovery code replaces the previous one. Store it outside the app.",
        server_time: now() }, 200);
    }
    if (path.startsWith("/v1/") && path !== "/v1/devices/enroll" && path !== "/v1/devices/recover") {
      const dev = await device(req, env);
      if (!dev) return fail("UNAUTHORIZED", "Valid device credential required", 401);
      if (dev.token_expires_at <= now()) return fail("TOKEN_EXPIRED", "Device token has expired", 401);
      if (dev.status !== "active" && !(method === "POST" && path === "/v1/devices/resume" && dev.status === "paused")) return fail("DEVICE_NOT_ACTIVE", "Device is not active", 403);
      if (method === "POST" && path === "/v1/devices/heartbeat") {
        const body = await readJson(req);
        const invalid = validateHeartbeat(body);
        if (invalid) return fail(invalid, "Heartbeat telemetry does not match the DMC v1 contract", 400);
        const telemetry = {
          app_version: body.app_version,
          worker_state: body.worker_state,
          capability_profile_version: body.capability_profile_version,
          available_resources: { memory_mb: body.available_resources.memory_mb, cpu_slots: body.available_resources.cpu_slots },
          thermal_status: body.thermal_status,
          battery_percent: body.battery_percent,
          charging: body.charging,
          network_class: body.network_class,
          observed_at: body.observed_at
        };
        const timestamp = now();
        const throttleBefore = new Date(Date.now() - 60_000).toISOString();
        const encoded = JSON.stringify(telemetry);
        await env.DB.prepare(`UPDATE devices SET last_seen=?, telemetry_json=?
          WHERE device_id=? AND (
            last_seen IS NULL OR last_seen<=? OR
            json_extract(telemetry_json,'$.charging') IS NOT json_extract(?, '$.charging') OR
            CAST(json_extract(telemetry_json,'$.battery_percent')>=40 AS INTEGER) IS NOT CAST(json_extract(?, '$.battery_percent')>=40 AS INTEGER) OR
            json_extract(telemetry_json,'$.network_class') IS NOT json_extract(?, '$.network_class') OR
            json_extract(telemetry_json,'$.thermal_status') IS NOT json_extract(?, '$.thermal_status')
          )`).bind(timestamp, encoded, dev.device_id, throttleBefore, encoded, encoded, encoded, encoded).run();
        return json({ server_time: timestamp, poll_after_seconds: 60, policy_revision: "1", control_state: dev.status });
      }
      if (method === "POST" && path === "/v1/devices/recovery/rotate") {
        const recoveryCode = randomId("dmc-recover", 32);
        await env.DB.prepare("UPDATE devices SET recovery_code_hash=? WHERE device_id=? AND status IN ('active','paused')")
          .bind(await hashText(recoveryCode), dev.device_id).run();
        return json({ recovery_code: recoveryCode, device_id: dev.device_id,
          notice: "Store this code outside the app. It replaces any previous recovery code." });
      }
      if (method === "POST" && path === "/v1/tasks/lease") {
        const body = await readJson(req);
        const supported = Array.isArray(body.supported_modules) && body.supported_modules.some((m: any) => m.module_id === "dmc.cpu.sha256" && m.module_version === "1.0.0");
        if (!supported) return fail("MODULE_NOT_SUPPORTED", "No compatible allow-listed module", 400);
        // Defense in depth: require fresh, safe telemetry before leasing compute.
        let telemetry: any = null;
        try { telemetry = dev.telemetry_json ? JSON.parse(dev.telemetry_json) : null; } catch { telemetry = null; }
        const telemetryFresh = !!dev.last_seen && (Date.now() - Date.parse(dev.last_seen)) <= 5 * 60 * 1000;
        const safeTelemetry = telemetryFresh && telemetry &&
          telemetry.charging === true &&
          Number(telemetry.battery_percent) >= 40 &&
          telemetry.network_class === "wifi" &&
          ["none", "light"].includes(telemetry.thermal_status);
        if (!safeTelemetry) return json({ task: null, retry_after_seconds: 60, deferred_reason: "DEVICE_SAFETY_GATE" });
        // Recover abandoned leases before selecting new work. Android may kill the
        // app or the phone may lose power after leasing; expired tasks must not stick.
        const timestamp = now();
        // Deadlines apply while queued as well as while a lease is active.
        await env.DB.prepare(`UPDATE tasks SET status='expired', failure_code='DEADLINE_EXCEEDED',
          completed_at=?, next_attempt_at=NULL
          WHERE status='queued' AND deadline_at IS NOT NULL AND deadline_at<=?`)
          .bind(timestamp,timestamp).run();
        // Expired leases consume an attempt. Retry only within the configured
        // attempt budget and deadline; otherwise move the task to terminal failure.
        await env.DB.batch([
          env.DB.prepare(`INSERT OR IGNORE INTO task_attempt_events
            (task_id,attempt_id,device_id,event_type,event_at,details_json)
            SELECT task_id,attempt_id,device_id,'lease_expired',?,
              json_object('attempt_count',attempt_count,'failure_code','LEASE_EXPIRED')
            FROM tasks WHERE status='leased' AND lease_expires_at IS NOT NULL AND lease_expires_at<=?`)
            .bind(timestamp,timestamp),
          env.DB.prepare(`UPDATE tasks SET
            status=CASE WHEN attempt_count < max_attempts AND (deadline_at IS NULL OR deadline_at>?) THEN 'queued' ELSE 'failed' END,
            next_attempt_at=CASE WHEN attempt_count < max_attempts AND (deadline_at IS NULL OR deadline_at>?)
              THEN strftime('%Y-%m-%dT%H:%M:%fZ','now','+' || min(300,15 * (1 << min(4,max(0,attempt_count-1)))) || ' seconds') ELSE NULL END,
            failure_code='LEASE_EXPIRED',
            completed_at=CASE WHEN attempt_count < max_attempts AND (deadline_at IS NULL OR deadline_at>?) THEN NULL ELSE ? END,
            device_id=NULL, attempt_id=NULL, lease_expires_at=NULL
            WHERE status='leased' AND lease_expires_at IS NOT NULL AND lease_expires_at<=?`)
            .bind(timestamp,timestamp,timestamp,timestamp,timestamp)
        ]);
        const memoryAvailableMb = Number(telemetry.available_resources?.memory_mb || 0);
        const cpuSlots = Number(telemetry.available_resources?.cpu_slots || 0);
        if (cpuSlots < 1) return json({ task: null, retry_after_seconds: 60, deferred_reason: "NO_CPU_CAPACITY" });
        // Android v1 executor is single-task only. Keep the server hard cap at
        // one until a later client version implements and tests parallel execution.
        const maxConcurrentTasks = 1;
        // Match declared task requirements against fresh worker telemetry before
        // leasing. A device must never receive work that exceeds its reported RAM.
        const task = await env.DB.prepare(`SELECT * FROM tasks WHERE status='queued'
          AND (next_attempt_at IS NULL OR next_attempt_at<=?)
          AND (deadline_at IS NULL OR deadline_at>?)
          AND COALESCE(CAST(json_extract(requirements_json,'$.min_memory_mb') AS INTEGER),0)<=?
          ORDER BY priority DESC, issued_at ASC LIMIT 1`).bind(timestamp,timestamp,memoryAvailableMb).first<any>();
        if (!task) return json({ task: null, retry_after_seconds: 15 });
        const attemptId = randomId("attempt"), expires = new Date(Date.now() + 60000).toISOString();
        const leaseBatch = await env.DB.batch([
          env.DB.prepare(`UPDATE tasks SET status='leased', device_id=?, attempt_id=?,
            lease_expires_at=?, attempt_count=attempt_count+1
            WHERE task_id=? AND status='queued'
              AND (next_attempt_at IS NULL OR next_attempt_at<=?)
              AND (deadline_at IS NULL OR deadline_at>?)
              AND COALESCE(CAST(json_extract(requirements_json,'$.min_memory_mb') AS INTEGER),0)<=?
              AND (SELECT COUNT(*) FROM tasks active
                WHERE active.device_id=? AND active.status='leased'
                  AND active.lease_expires_at>?) < ?)`)
            .bind(dev.device_id, attemptId, expires, task.task_id, timestamp, timestamp,
              memoryAvailableMb, dev.device_id, timestamp, maxConcurrentTasks),
          env.DB.prepare(`INSERT OR IGNORE INTO task_attempt_events
            (task_id,attempt_id,device_id,event_type,event_at,details_json)
            SELECT task_id,attempt_id,device_id,'leased',?,json_object('attempt_count',attempt_count)
            FROM tasks WHERE task_id=? AND status='leased' AND device_id=? AND attempt_id=?`)
            .bind(timestamp,task.task_id,dev.device_id,attemptId)
        ]);
        if (!leaseBatch[0].meta.changes) return json({ task: null, retry_after_seconds: 5 });
        return json({ task: { protocol_version: 1, task_id: task.task_id, attempt_id: attemptId,
          module_id: task.module_id, module_version: task.module_version, module_digest: task.module_digest,
          input_sha256: task.input_sha256, input_inline_base64: task.input_b64,
          requirements: JSON.parse(task.requirements_json), limits: JSON.parse(task.limits_json),
          issued_at: task.issued_at, lease_expires_at: expires, nonce: randomId("nonce", 18) } });
      }
      const resultMatch = path.match(/^\/v1\/tasks\/([A-Za-z0-9_-]+)\/result$/);
      if (method === "POST" && resultMatch) {
        const body = await readJson(req);
        if (!body || typeof body !== "object" || Array.isArray(body) ||
            body.protocol_version !== 1 || typeof body.attempt_id !== "string" ||
            body.attempt_id.length < 16 || body.attempt_id.length > 128) {
          return fail("INVALID_RESULT_ENVELOPE", "Result envelope does not match DMC protocol v1", 400);
        }
        const resultTime = now();
        const task = await env.DB.prepare("SELECT * FROM tasks WHERE task_id=? AND device_id=? AND attempt_id=?")
          .bind(resultMatch[1],dev.device_id,body.attempt_id).first<any>();
        if (!task || task.status !== "leased" || task.lease_expires_at <= resultTime ||
            (task.deadline_at && task.deadline_at <= resultTime)) return fail("LEASE_EXPIRED", "Task lease is invalid or task deadline has passed", 410);
        let verified = false;
        try { verified = await verifyResult(dev,task,body); } catch { verified = false; }
        if (!verified) return fail("RESULT_VERIFICATION_FAILED", "Result signature or deterministic output verification failed", 400);
        const finalizeBatch = await env.DB.batch([
          env.DB.prepare("UPDATE tasks SET status='verified', result_json=?, completed_at=? WHERE task_id=? AND status='leased' AND device_id=? AND attempt_id=? AND lease_expires_at>? AND (deadline_at IS NULL OR deadline_at>?)")
            .bind(JSON.stringify({ output_sha256: body.output_sha256, duration_ms: body.execution.duration_ms }),resultTime,task.task_id,dev.device_id,body.attempt_id,resultTime,resultTime),
          env.DB.prepare(`INSERT OR IGNORE INTO task_attempt_events
            (task_id,attempt_id,device_id,event_type,event_at,details_json)
            SELECT task_id,attempt_id,device_id,'verified',?,
              json_object('duration_ms',?,'output_sha256',?)
            FROM tasks WHERE task_id=? AND status='verified' AND device_id=? AND attempt_id=?`)
            .bind(resultTime,body.execution.duration_ms,body.output_sha256,task.task_id,dev.device_id,body.attempt_id)
        ]);
        if (!finalizeBatch[0].meta.changes) return fail("TASK_STATE_CONFLICT", "Task was already finalized or reassigned", 409);
        return json({ accepted: true, verification_state: "verified", server_time: now() }, 202);
      }
      const failMatch = path.match(/^\/v1\/tasks\/([A-Za-z0-9_-]+)\/fail$/);
      if (method === "POST" && failMatch) {
        const body = await readJson(req);
        if (!body || typeof body !== "object" || Array.isArray(body) ||
            typeof body.attempt_id !== "string" || body.attempt_id.length < 16 ||
            body.attempt_id.length > 128) {
          return fail("INVALID_FAILURE_ENVELOPE", "Failure report requires a valid attempt ID", 400);
        }
        const timestamp = now();
        const task = await env.DB.prepare("SELECT attempt_count,max_attempts,deadline_at FROM tasks WHERE task_id=? AND device_id=? AND attempt_id=? AND status='leased' AND lease_expires_at>?")
          .bind(failMatch[1],dev.device_id,body.attempt_id,timestamp).first<any>();
        if (!task) return fail("TASK_STATE_CONFLICT", "Task lease is no longer active", 409);
        const delaySeconds = Math.min(300, 15 * (2 ** Math.min(4, Math.max(0, Number(task.attempt_count) - 1))));
        const retryAt = new Date(Date.now() + delaySeconds * 1000).toISOString();
        const canRetry = Number(task.attempt_count) < Number(task.max_attempts) &&
          (!task.deadline_at || Date.parse(task.deadline_at) > Date.parse(retryAt));
        const failed = await env.DB.prepare(`UPDATE tasks SET
          status=?, failure_code=?, next_attempt_at=?, completed_at=?,
          device_id=NULL, attempt_id=NULL, lease_expires_at=NULL
          WHERE task_id=? AND device_id=? AND attempt_id=? AND status='leased' AND lease_expires_at>?`)
          .bind(canRetry ? "queued" : "failed", String(body.failure_code || "EXECUTION_ERROR").slice(0,48),
            canRetry ? retryAt : null, canRetry ? null : timestamp, failMatch[1], dev.device_id, body.attempt_id, timestamp).run();
        if (!failed.meta.changes) return fail("TASK_STATE_CONFLICT", "Task lease is no longer active", 409);
        return json({ accepted: true, task_state: canRetry ? "queued" : "failed",
          retry_after_seconds: canRetry ? delaySeconds : null, server_time: timestamp }, 202);
      }
      if (method === "POST" && path === "/v1/devices/pause") {
        await env.DB.prepare("UPDATE devices SET status='paused' WHERE device_id=?").bind(dev.device_id).run();
        return json({ state: "paused", server_time: now() });
      }
      if (method === "POST" && path === "/v1/devices/resume") {
        await env.DB.prepare("UPDATE devices SET status='active' WHERE device_id=?").bind(dev.device_id).run();
        return json({ state: "active", server_time: now() });
      }
    }
    return fail("NOT_FOUND", "Route not found", 404);
    } catch (error) {
      if (error instanceof ApiError) return fail(error.code, error.message, error.status);
      return fail("INTERNAL_ERROR", "The request could not be processed", 500, true);
    }
  }
};
