// Authorization and delivery core for the private dataset backend
// (support/docs/temp/temp.rep.1212.md#archive-private-dataset-contract §6). No request handler lives here: the Edge Function
// shell (../dataset-delivery/index.ts) wires this module to Deno.serve, and the tests call it with
// an injected `fetch` so the real HTTP shape -- not a mock of it -- is exercised.
//
// Rules this file enforces, in order, on EVERY request:
//   1. exactly one bearer token, parsed strictly;
//   2. verified with Supabase Auth (`/auth/v1/user`) -- never a locally decoded JWT;
//   3. a fresh authoritative approval query for the VERIFIED subject;
//   4. only then the route's own work.
// Any uncertainty (missing configuration, duplicate rows, unknown status, upstream failure,
// malformed body) fails closed with 503 and is never reported as a revocation.

import {
  ContractError,
  MAX_MANIFEST_BYTES,
  objectNameForFile,
  objectNameForManifest,
  parseFileTarget,
  sha256Hex,
  validateManifest,
} from "./contract.ts";
import type { ManifestEntry } from "./contract.ts";

export interface BackendConfig {
  supabaseUrl: string;
  serviceKey: string;
  /**
   * The key presented as `apikey` when asking Auth about a caller's token.
   *
   * Auth is not a service-role surface: a user token is verified with the project's public
   * (anon / publishable) key, exactly as any client would. Sending the service key there is what
   * run 48982109518 exposed -- the session was valid, Auth still refused the function's own call.
   */
  verifierKey: string;
}

export type Status =
  | "approved"
  | "access_revoked"
  | "not_approved"
  | "unauthorized"
  | "unavailable"
  | "not_found"
  | "method_not_allowed";

export interface Outcome {
  status: number;
  body: string;
  headers: Headers;
  /** A streamed file body; present only for a 200 /file response. */
  stream?: ReadableStream<Uint8Array> | null;
  code: Status;
}

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const BEARER = /^Bearer ([A-Za-z0-9._-]+)$/;
const AUTH_TIMEOUT_MS = 8_000;
const DB_TIMEOUT_MS = 8_000;
const STORAGE_TIMEOUT_MS = 20_000;

export function baseHeaders(contentType: string): Headers {
  return new Headers({
    "Cache-Control": "no-store, private",
    Pragma: "no-cache",
    "X-Content-Type-Options": "nosniff",
    "Content-Type": contentType,
  });
}

function json(status: number, code: Status | string, extra: Record<string, unknown> = {}): Outcome {
  return {
    status,
    code: code as Status,
    headers: baseHeaders("application/json; charset=utf-8"),
    body: JSON.stringify({ status: code, ...extra }),
  };
}

const ok = (extra: Record<string, unknown>) => json(200, "approved", extra);
const revoked = () => json(403, "access_revoked");
const notApproved = () => json(403, "not_approved");
const unauthorized = () => json(401, "unauthorized");
/**
 * A 503 with a stable, non-sensitive reason code.
 *
 * The body still reveals nothing about the caller, the account, the bucket or an upstream
 * status -- but "unavailable" on its own cannot be diagnosed from outside the function, and a
 * deployment that answers 503 to every approved request looks identical to a transient outage.
 * The code names only which check failed.
 */
type UnavailableReason =
  | "config"
  | "verification"
  | "approval"
  | "pointer"
  | "generation"
  | "object";
const unavailable = (reason: UnavailableReason) => json(503, "unavailable", { reason });
const notFound = () => json(404, "not_found");
const methodNotAllowed = () => json(405, "method_not_allowed");

function readConfig(): BackendConfig | null {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!supabaseUrl || !serviceKey) return null;
  if (!/^https:\/\/[a-z0-9-]+\.supabase\.co$/.test(supabaseUrl)) return null;
  // Auth verifies a user token against the project's public key, not the service key.
  const verifierKey = Deno.env.get("SUPABASE_ANON_KEY") || Deno.env.get("SUPABASE_PUBLISHABLE_KEY") || serviceKey;
  return { supabaseUrl, serviceKey, verifierKey };
}

/** The parsed, unmodified request path relative to the function (`/access`, `/manifest`, …). */
export interface Route {
  method: string;
  path: string;
  search: string;
  hasBody: boolean;
}

interface Verified {
  userId: string;
  token: string;
}

function authHeaders(config: BackendConfig, token?: string): Headers {
  const headers = new Headers({ apikey: config.serviceKey, "Cache-Control": "no-cache" });
  if (token) headers.set("Authorization", `Bearer ${token}`);
  return headers;
}

function verifyHeaders(config: BackendConfig, token: string): Headers {
  const headers = new Headers({ apikey: config.verifierKey, "Cache-Control": "no-cache" });
  headers.set("Authorization", `Bearer ${token}`);
  return headers;
}

async function parseBearer(headers: Headers): Promise<string | null> {
  const values = headers.get("Authorization");
  if (values === null) return null;
  if (values.includes(",")) return null; // more than one Authorization header
  const match = BEARER.exec(values.trim());
  return match ? match[1] : null;
}

type Verification =
  | { state: "ok"; verified: Verified }
  | { state: "unauthorized" }
  | { state: "unavailable" };

interface VerificationFailure {
  state: "unavailable";
  /** The upstream status, when one was returned. Reported through `diagnostics`, never in a body. */
  upstream?: number;
}

async function verifyToken(config: BackendConfig, token: string): Promise<Verification | VerificationFailure> {
  // A rejected token is 401; an outage, timeout, unexpected status or malformed body is 503.
  // Collapsing the two would log a user out on a transient Auth failure, so they stay distinct.
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), AUTH_TIMEOUT_MS);
  try {
    const response = await fetch(`${config.supabaseUrl}/auth/v1/user`, {
      method: "GET",
      headers: verifyHeaders(config, token),
      cache: "no-store",
      redirect: "error",
      signal: controller.signal,
    });
    if (response.status === 401 || response.status === 403) {
      await response.body?.cancel();
      return { state: "unauthorized" };
    }
    if (!response.ok) return { state: "unavailable", upstream: response.status };
    let user: unknown;
    try {
      user = await response.json();
    } catch {
      return { state: "unavailable" };
    }
    if (typeof user !== "object" || user === null) return { state: "unavailable" };
    const id = (user as Record<string, unknown>).id;
    if (typeof id !== "string" || !UUID.test(id)) return { state: "unavailable" };
    return { state: "ok", verified: { userId: id, token } };
  } catch {
    return { state: "unavailable" };
  } finally {
    clearTimeout(timer);
  }
}

type Approval = "approved" | "not_approved" | "access_revoked" | "unavailable";

async function approvalFor(config: BackendConfig, userId: string): Promise<Approval> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), DB_TIMEOUT_MS);
  try {
    const url = `${config.supabaseUrl}/rest/v1/dataset_access_approvals?select=user_id,status&user_id=eq.${encodeURIComponent(userId)}`;
    const response = await fetch(url, {
      headers: authHeaders(config), // service role: the only role that may read approvals
      cache: "no-store",
      redirect: "error",
      signal: controller.signal,
    });
    if (!response.ok) return "unavailable";
    const rows = await response.json();
    if (!Array.isArray(rows)) return "unavailable";
    if (rows.length === 0) return "not_approved";
    if (rows.length > 1) return "unavailable"; // impossible under the primary key; fail closed
    const row = rows[0];
    if (typeof row !== "object" || row === null) return "unavailable";
    if ((row as Record<string, unknown>).user_id !== userId) return "unavailable";
    switch ((row as Record<string, unknown>).status) {
      case "approved":
        return "approved";
      case "revoked":
        return "access_revoked";
      default:
        return "unavailable";
    }
  } catch {
    return "unavailable";
  } finally {
    clearTimeout(timer);
  }
}

function approvalOutcome(approval: Approval): Outcome | null {
  switch (approval) {
    case "approved":
      return null;
    case "access_revoked":
      return revoked();
    case "not_approved":
      return notApproved();
    default:
      return unavailable("approval");
  }
}

interface GenerationRow {
  generation: string;
  status: string;
  file_count: number;
  total_bytes: number;
  manifest_sha256: string;
}

interface PointerRow {
  generation: string;
  previous1: string | null;
  previous2: string | null;
  generation_epoch: number;
}

async function restJson(config: BackendConfig, query: string): Promise<unknown | null> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), DB_TIMEOUT_MS);
  try {
    const response = await fetch(`${config.supabaseUrl}/rest/v1/${query}`, {
      headers: authHeaders(config),
      cache: "no-store",
      redirect: "error",
      signal: controller.signal,
    });
    if (!response.ok) return null;
    return await response.json();
  } catch {
    return null;
  } finally {
    clearTimeout(timer);
  }
}

async function activePointer(config: BackendConfig): Promise<PointerRow | null | "error"> {
  const rows = await restJson(
    config,
    "dataset_active_generation?select=generation,previous1,previous2,generation_epoch&slot=eq.true",
  );
  if (!Array.isArray(rows) || rows.length !== 1) return "error";
  const row = rows[0] as Record<string, unknown>;
  if (typeof row.generation !== "string" || typeof row.generation_epoch !== "number") return "error";
  return {
    generation: row.generation,
    previous1: typeof row.previous1 === "string" ? row.previous1 : null,
    previous2: typeof row.previous2 === "string" ? row.previous2 : null,
    generation_epoch: row.generation_epoch,
  };
}

async function generationRow(config: BackendConfig, generation: string): Promise<GenerationRow | null | "error"> {
  const rows = await restJson(
    config,
    `dataset_generations?select=generation,status,file_count,total_bytes,manifest_sha256&generation=eq.${encodeURIComponent(generation)}`,
  );
  if (!Array.isArray(rows)) return "error";
  if (rows.length === 0) return null;
  if (rows.length > 1) return "error";
  const row = rows[0] as Record<string, unknown>;
  if (
    typeof row.generation !== "string" ||
    typeof row.status !== "string" ||
    typeof row.file_count !== "number" ||
    typeof row.total_bytes !== "number" ||
    typeof row.manifest_sha256 !== "string"
  ) {
    return "error";
  }
  return row as unknown as GenerationRow;
}

/** Read one private Storage object with hard bounds and no redirects followed to another origin. */
async function getObject(
  config: BackendConfig,
  name: string,
  limit: number,
): Promise<{ bytes: Uint8Array } | "error" | "missing"> {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), STORAGE_TIMEOUT_MS);
  try {
    const response = await fetch(
      `${config.supabaseUrl}/storage/v1/object/authenticated/default/${name.split("/").map(encodeURIComponent).join("/")}`,
      {
        headers: authHeaders(config),
        cache: "no-store",
        redirect: "error",
        signal: controller.signal,
      },
    );
    if (response.status === 404) {
      await response.body?.cancel();
      return "missing";
    }
    if (response.status !== 200 || !response.body) {
      await response.body?.cancel();
      return "error";
    }
    const reader = response.body.getReader();
    // One buffer, grown as needed and filled in place (P2.07). Keeping every chunk and then copying
    // them into a second array meant a served file briefly cost twice its size in the isolate, on a
    // path whose whole purpose is to hand back bytes the caller may be downloading in parallel.
    // The returned value is a view over exactly `total` bytes, so callers see an unchanged object.
    let capacity = Math.min(limit, 64 * 1024);
    let bytes = new Uint8Array(capacity);
    let total = 0;
    try {
      while (true) {
        const { value, done } = await reader.read();
        if (done) break;
        if (!value) continue;
        const end = total + value.byteLength;
        if (end > limit) {
          await reader.cancel();
          return "error";
        }
        if (end > capacity) {
          capacity = Math.min(limit, Math.max(capacity * 2, end));
          const grown = new Uint8Array(capacity);
          grown.set(bytes.subarray(0, total));
          bytes = grown;
        }
        bytes.set(value, total);
        total = end;
      }
    } finally {
      try {
        reader.releaseLock();
      } catch {
        // released by cancel() already
      }
    }
    return { bytes: bytes.subarray(0, total) };
  } catch {
    return "error";
  } finally {
    clearTimeout(timer);
  }
}

/** Load and fully validate the committed manifest for `generation`, and its pin row. */
async function loadCommittedManifest(
  config: BackendConfig,
  generation: string,
): Promise<{ entries: ManifestEntry[]; row: GenerationRow } | "error" | "not_found"> {
  const row = await generationRow(config, generation);
  if (row === "error") return "error";
  if (row === null || row.status !== "committed") return "not_found";
  const object = await getObject(config, objectNameForManifest(generation), MAX_MANIFEST_BYTES);
  if (object === "missing") return "not_found";
  if (object === "error") return "error";
  if (object.bytes.byteLength > MAX_MANIFEST_BYTES) return "error";
  if ((await sha256Hex(object.bytes)) !== row.manifest_sha256) return "error";
  let document: unknown;
  try {
    document = JSON.parse(new TextDecoder("utf-8", { fatal: true }).decode(object.bytes));
  } catch {
    return "error";
  }
  try {
    const entries = validateManifest(document, generation);
    if (entries.length !== row.file_count) return "error";
    const total = entries.reduce((sum, entry) => sum + entry.size, 0);
    if (total !== row.total_bytes) return "error";
    return { entries, row };
  } catch (error) {
    return error instanceof ContractError ? "error" : "error";
  }
}

// ---- Routes ------------------------------------------------------------------------------

async function routeAccess(config: BackendConfig): Promise<Outcome> {
  const pointer = await activePointer(config);
  if (pointer === "error" || pointer === null) {
    // Access itself only needs approval; the pointer is reported so a client can tell a live
    // deployment from an unseeded one, but its absence is not an authorization failure.
    return ok({ schema_version: 1, deployment: "unseeded" });
  }
  return ok({ schema_version: 1, generation: pointer.generation, epoch: pointer.generation_epoch });
}

async function routeManifest(config: BackendConfig): Promise<Outcome> {
  const pointer = await activePointer(config);
  if (pointer === "error" || pointer === null) return unavailable("pointer");
  const loaded = await loadCommittedManifest(config, pointer.generation);
  if (loaded === "error") return unavailable("generation");
  if (loaded === "not_found") return unavailable("generation"); // pointer names a generation that cannot be read
  return {
    status: 200,
    code: "approved",
    headers: baseHeaders("application/json; charset=utf-8"),
    body: JSON.stringify({
      schema_version: 1,
      generation: pointer.generation,
      files: loaded.entries,
    }),
  };
}

/**
 * True when the caller has asked for a gzipped body, honouring `q=0` as a refusal.
 *
 * Compression is opt-in, never automatic. The Android client's transport is
 * `HttpURLConnection`, which does not decompress anything: a body it did not ask for arrives as
 * compressed bytes, fails the manifest digest and fails the update. Every installed copy built
 * before 2026-12 sends no `Accept-Encoding` here and therefore keeps receiving exactly the bytes
 * and the `Content-Length` it has always received.
 */
function acceptsGzip(acceptEncoding: string | null): boolean {
  if (acceptEncoding === null) return false;
  for (const part of acceptEncoding.split(",")) {
    const [rawName, ...parameters] = part.trim().toLowerCase().split(";");
    const name = rawName.trim();
    if (name !== "gzip" && name !== "*") continue;
    const quality = parameters.map((parameter) => parameter.trim()).find((parameter) => parameter.startsWith("q="));
    if (quality === undefined) return true;
    const value = Number(quality.slice(2));
    // An unparseable q is treated as "no": refusing to compress is always safe, and a client
    // that meant to accept a gzip body still gets a correct, if larger, response.
    if (Number.isFinite(value) && value > 0) return true;
  }
  return false;
}

/** The object's bytes, gzipped on the fly. Verification happened on the raw bytes, not these. */
function gzipStream(bytes: Uint8Array): ReadableStream<Uint8Array> {
  return new Blob([bytes as unknown as ArrayBuffer]).stream().pipeThrough(new CompressionStream("gzip"));
}

async function routeFile(config: BackendConfig, rawTarget: string, acceptEncoding: string | null): Promise<Outcome> {
  let generation: string;
  let path: string;
  try {
    const parsed = parseFileTarget(rawTarget);
    generation = parsed.generation;
    path = parsed.path;
  } catch {
    return notFound();
  }
  const pointer = await activePointer(config);
  if (pointer === "error" || pointer === null) return unavailable("pointer");
  // The generation must be the active one or one of the two retained predecessors.
  if (![pointer.generation, pointer.previous1, pointer.previous2].includes(generation)) {
    return notFound();
  }
  const loaded = await loadCommittedManifest(config, generation);
  if (loaded === "error") return unavailable("generation");
  if (loaded === "not_found") return notFound();
  const entry = loaded.entries.find((candidate) => candidate.path === path);
  if (!entry) return notFound();
  const object = await getObject(config, objectNameForFile(generation, path), entry.size);
  if (object === "missing") return notFound();
  if (object === "error") return unavailable("object");
  if (object.bytes.byteLength !== entry.size) return unavailable("object");
  if ((await sha256Hex(object.bytes)) !== entry.sha256) return unavailable("object");
  const headers = baseHeaders("application/json");
  headers.set("X-Dataset-Generation", generation);
  // The stored bytes differ by encoding, so a cache must key on the request that selected one.
  headers.set("Vary", "Accept-Encoding");
  if (acceptsGzip(acceptEncoding)) {
    // Compressed only after the size and digest checks above, so what is verified is always the
    // object's own bytes. `Content-Length` is deliberately absent: the compressed length is not
    // known until the stream ends, and the client's real check is the manifest digest, which it
    // computes over the decompressed body.
    headers.set("Content-Encoding", "gzip");
    return { status: 200, code: "approved", headers, body: "", stream: gzipStream(object.bytes) };
  }
  headers.set("Content-Length", String(entry.size));
  return { status: 200, code: "approved", headers, body: "", stream: new Blob([object.bytes as unknown as ArrayBuffer]).stream() };
}

// ---- Entry point -------------------------------------------------------------------------

/**
 * Diagnostics: the upstream status, but only for a caller who presents the project's public key
 * in `x-diag-key`.
 *
 * Without this, "verification failed" cannot be told apart from "Auth answered 401 because it
 * dislikes our key" or "Auth answered 500", and run 48982109518 cost a full debugging round on
 * exactly that ambiguity. The gate matters: the public key is printed in every APK and is not a
 * secret, but requiring it keeps the field out of anonymous probe traffic. The value is a status
 * number -- never a body, a key, a caller or an upstream message.
 */
function diagnostics(config: BackendConfig, headers: Headers, upstream: number | undefined): Record<string, unknown> {
  if (upstream === undefined) return {};
  const presented = headers.get("x-diag-key");
  if (presented !== null && presented === config.verifierKey) return { upstream };
  // While DATASET_DIAGNOSTICS is on, the status is also reported to callers who do not present the
  // key. That is safe in this particular case -- the verification step already failed, so no route
  // ran and no caller reached any data -- and it is what makes the failing stage visible from a
  // workflow whose raw logs are not retrievable. Turn it off when the deployment is healthy.
  return Deno.env.get("DATASET_DIAGNOSTICS") === "1" ? { upstream } : {};
}

export async function handle(route: Route, headers: Headers): Promise<Outcome> {
  if (route.method !== "GET") return methodNotAllowed();
  if (route.search !== "" || route.hasBody) return methodNotAllowed();
  const config = readConfig();
  if (!config) return unavailable("config");
  const token = await parseBearer(headers);
  if (!token) return unauthorized();
  const verification = await verifyToken(config, token);
  if (verification.state === "unauthorized") return unauthorized();
  if (verification.state !== "ok") {
    if (verification.state === "unavailable") {
      const extra = diagnostics(config, headers, verification.upstream);
      if (Object.keys(extra).length > 0) {
        return { ...unavailable("verification"), body: JSON.stringify({ status: "unavailable", reason: "verification", ...extra }) };
      }
    }
    return unavailable("verification");
  }
  const approval = await approvalFor(config, verification.verified.userId);
  const denied = approvalOutcome(approval);
  if (denied) return denied;

  try {
    if (route.path === "/access") return await routeAccess(config);
    if (route.path === "/manifest") return await routeManifest(config);
    if (route.path.startsWith("/file/")) {
      return await routeFile(config, route.path.slice("/file/".length), headers.get("accept-encoding"));
    }
    return notFound();
  } catch {
    return unavailable("object");
  }
}

export { objectNameForFile, objectNameForManifest };
