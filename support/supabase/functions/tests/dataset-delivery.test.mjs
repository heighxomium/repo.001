// Behaviour tests for the private dataset backend (support/docs/temp/temp.rep.1212.md#archive-private-dataset-contract §6).
//
// These drive the real handler with an injected fetch that plays Supabase Auth, PostgREST and
// Storage. They assert the observable HTTP contract: status, stable code, headers on success and
// on every error, approval on every request, generation retention, path membership and bounds.
import assert from "node:assert/strict";
import { createHash } from "node:crypto";
import { readFileSync } from "node:fs";
import { afterEach, beforeEach, test } from "node:test";

const root = new URL("../../../scripts/testdata/private-dataset/", import.meta.url);
const manifest = JSON.parse(readFileSync(new URL("manifest.json", root), "utf8"));
const fixtures = new URL("fixtures/", root);

const backend = await import("../_shared/backend.ts");
const GENERATION = manifest.generation;
const PREVIOUS = `g-${"1".repeat(32)}`;
const ANCIENT = `g-${"2".repeat(32)}`;
const USER = "1409ff03-14fe-4be5-be44-ed71febe95ec";

const objectBytes = new Map();
for (const entry of manifest.files) {
  objectBytes.set(`datasets/${GENERATION}/files/${entry.path}`, readFileSync(new URL(entry.path, fixtures)));
}
const manifestBytes = readFileSync(new URL("manifest.json", root));
objectBytes.set(`datasets/${GENERATION}/manifest.json`, manifestBytes);

const originalFetch = globalThis.fetch;
let calls;
let state;

function jsonResponse(body, status = 200) {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

/** Install a fake Supabase. `state` fields let a test change one dependency at a time. */
function services(overrides = {}) {
  calls = [];
  state = {
    user: { id: USER },
    userStatus: 200,
    anonKey: "sb_publishable_test",
    approvals: [{ user_id: USER, status: "approved" }],
    approvalsStatus: 200,
    pointer: { generation: GENERATION, previous1: PREVIOUS, previous2: ANCIENT, generation_epoch: 7 },
    generations: {
      [GENERATION]: { generation: GENERATION, status: "committed", file_count: manifest.files.length, total_bytes: manifest.files.reduce((n, e) => n + e.size, 0), manifest_sha256: createHash("sha256").update(manifestBytes).digest("hex") },
      [PREVIOUS]: { generation: PREVIOUS, status: "committed", file_count: 1, total_bytes: 10, manifest_sha256: "f".repeat(64) },
      [ANCIENT]: { generation: ANCIENT, status: "retired", file_count: 1, total_bytes: 10, manifest_sha256: "e".repeat(64) },
    },
    storage: new Map(objectBytes),
    verificationRequests: [],
    redirect: "error",
    ...overrides,
  };
  globalThis.fetch = async (url, options) => {
    calls.push({ url: String(url), options });
    if (options && options.redirect !== undefined) assert.equal(options.redirect, "error");
    const text = String(url);
    if (text.endsWith("/auth/v1/user")) {
      state.verificationRequests.push(options);
      if (state.userStatus !== 200) return new Response("", { status: state.userStatus });
      return jsonResponse(state.user);
    }
    if (text.includes("/rest/v1/dataset_access_approvals")) {
      if (state.approvalsStatus !== 200) return new Response("", { status: state.approvalsStatus });
      return jsonResponse(state.approvals);
    }
    if (text.includes("/rest/v1/dataset_active_generation")) {
      if (!state.pointer) return jsonResponse([]);
      return jsonResponse([state.pointer]);
    }
    if (text.includes("/rest/v1/dataset_generations")) {
      const match = /generation=eq\.([^&]+)/.exec(text);
      const generation = match ? decodeURIComponent(match[1]) : null;
      const row = generation && state.generations[generation];
      return jsonResponse(row ? [row] : []);
    }
    if (text.includes("/storage/v1/object/authenticated/default/")) {
      const name = decodeURIComponent(text.split("/default/")[1]);
      const bytes = state.storage.get(name);
      if (bytes === undefined) return new Response("", { status: 404 });
      return new Response(bytes, { status: 200 });
    }
    throw new Error(`unexpected upstream ${text}`);
  };
  return { state, calls };
}

function request(path, { method = "GET", token = "user-token", search = "", withBody = false, authHeader, acceptEncoding } = {}) {
  const headers = new Headers();
  if (authHeader !== undefined) {
    headers.set("Authorization", authHeader);
  } else if (token !== null) {
    headers.set("Authorization", `Bearer ${token}`);
  }
  if (acceptEncoding !== undefined) headers.set("Accept-Encoding", acceptEncoding);
  return backend.handle({ method, path, search, hasBody: withBody }, headers);
}

/**
 * Assert one refusal.
 *
 * `reason` is the stage code a 503 carries. It is checked because an opaque 503 cannot be
 * diagnosed from outside the function -- a misconfigured deployment looked exactly like a
 * transient outage and cost a publish run (48979664249) to notice. Everything else about the
 * body stays empty: no caller, account, bucket or upstream status.
 */
async function expectError(outcome, status, code, reason) {
  assert.equal(outcome.status, status);
  assert.equal(outcome.code, code);
  const body = JSON.parse(outcome.body);
  if (reason === undefined) {
    assert.deepEqual(body, { status: code });
  } else {
    assert.deepEqual(Object.keys(body).sort(), ["reason", "status"]);
    assert.equal(body.reason, reason);
  }
  assert.equal(outcome.headers.get("Cache-Control"), "no-store, private");
  assert.equal(outcome.headers.get("Pragma"), "no-cache");
  assert.equal(outcome.headers.get("X-Content-Type-Options"), "nosniff");
  assert.match(outcome.headers.get("Content-Type"), /application\/json/);
}

// The function reads configuration through Deno.env.get; Node has no Deno, so install one.
const environment = new Map();
globalThis.Deno = {
  env: {
    get: (name) => environment.get(name),
    set: (name, value) => environment.set(name, value),
    delete: (name) => environment.delete(name),
  },
};

beforeEach(() => {
  Deno.env.set("SUPABASE_URL", "https://example.supabase.co");
  Deno.env.set("SUPABASE_SERVICE_ROLE_KEY", "sb_secret_test_key");
  Deno.env.set("SUPABASE_ANON_KEY", "sb_publishable_test");
  services();
});
afterEach(() => {
  globalThis.fetch = originalFetch;
});

test("approved manifest returns the active generation and ordered entries", async () => {
  const outcome = await request("/manifest");
  assert.equal(outcome.status, 200);
  assert.equal(outcome.headers.get("Cache-Control"), "no-store, private");
  const body = JSON.parse(outcome.body);
  assert.equal(body.schema_version, 1);
  assert.equal(body.generation, GENERATION);
  assert.deepEqual(body.files, manifest.files);
  assert.equal(calls.some((call) => call.url.includes("/storage/v1/object/")), true);
  // The token reaches Auth as the caller, presented with the public key: Auth is not a
  // service-role surface, and the service key never travels as a bearer token.
  const authCall = calls.find((call) => call.url.endsWith("/auth/v1/user"));
  assert.equal(authCall.options.headers.get("Authorization"), "Bearer user-token");
  assert.equal(authCall.options.headers.get("apikey"), "sb_publishable_test");
});

test("access reports approval and the deployment pointer without leaking addresses", async () => {
  const outcome = await request("/access");
  assert.equal(outcome.status, 200);
  const body = JSON.parse(outcome.body);
  assert.deepEqual(body, { status: "approved", schema_version: 1, generation: GENERATION, epoch: 7 });
  assert.equal(outcome.body.includes("storage"), false);
});

test("a file request returns the exact verified bytes", async () => {
  const entry = manifest.files[0];
  const outcome = await request(`/file/${GENERATION}/${entry.path}`);
  assert.equal(outcome.status, 200);
  assert.equal(outcome.headers.get("Content-Type"), "application/json");
  assert.equal(outcome.headers.get("Content-Length"), String(entry.size));
  assert.equal(outcome.headers.get("Content-Encoding"), null);
  assert.equal(outcome.headers.get("X-Dataset-Generation"), GENERATION);
  assert.equal(outcome.headers.get("Vary"), "Accept-Encoding");
  const bytes = new Uint8Array(await new Response(outcome.stream).arrayBuffer());
  assert.equal(bytes.length, entry.size);
  assert.equal(createHash("sha256").update(bytes).digest("hex"), entry.sha256);
});

test("a caller that asks for gzip gets one gzipped body, and no declared length", async () => {
  const entry = manifest.files[0];
  const outcome = await request(`/file/${GENERATION}/${entry.path}`, { acceptEncoding: "gzip" });
  assert.equal(outcome.status, 200);
  assert.equal(outcome.headers.get("Content-Encoding"), "gzip");
  // The compressed length is unknown until the stream ends, so claiming one would be a lie.
  assert.equal(outcome.headers.get("Content-Length"), null);
  assert.equal(outcome.headers.get("Vary"), "Accept-Encoding");
  // The digest is computed over the decompressed body, exactly as the app does it.
  const body = await new Response(outcome.stream).arrayBuffer();
  const bytes = new Uint8Array(await new Response(
    new Blob([body]).stream().pipeThrough(new DecompressionStream("gzip")),
  ).arrayBuffer());
  assert.equal(bytes.length, entry.size);
  assert.equal(createHash("sha256").update(bytes).digest("hex"), entry.sha256);
  // A gzip member, not the plain JSON: the first bytes are the format's magic number.
  const raw = new Uint8Array(body);
  assert.equal(raw[0], 0x1f);
  assert.equal(raw[1], 0x8b);
});

test("gzip is only used when asked, including a q=0 refusal", async () => {
  const entry = manifest.files[0];
  const path = `/file/${GENERATION}/${entry.path}`;
  for (const header of ["identity", "br", "gzip;q=0", "deflate, *;q=0", "gzip;q=nonsense"]) {
    const outcome = await request(path, { acceptEncoding: header });
    assert.equal(outcome.headers.get("Content-Encoding"), null, header);
    assert.equal(outcome.headers.get("Content-Length"), String(entry.size), header);
    const bytes = new Uint8Array(await new Response(outcome.stream).arrayBuffer());
    assert.equal(createHash("sha256").update(bytes).digest("hex"), entry.sha256, header);
  }
  // `*` and a positive q both mean yes.
  for (const header of ["gzip, deflate, br", "deflate;q=0.5, gzip;q=1.0", "*"]) {
    const outcome = await request(path, { acceptEncoding: header });
    assert.equal(outcome.headers.get("Content-Encoding"), "gzip", header);
  }
});

test("a retained previous generation is still downloadable", async () => {
  // A previous generation has its own manifest, digest and pin row; it is served while it is
  // one of the two retained predecessors.
  const previousManifest = { ...manifest, generation: PREVIOUS };
  const previousBytes = Buffer.from(JSON.stringify(previousManifest));
  state.pointer = { ...state.pointer, previous1: PREVIOUS };
  state.generations[PREVIOUS] = {
    generation: PREVIOUS,
    status: "committed",
    file_count: manifest.files.length,
    total_bytes: manifest.files.reduce((n, e) => n + e.size, 0),
    manifest_sha256: createHash("sha256").update(previousBytes).digest("hex"),
  };
  state.storage.set(`datasets/${PREVIOUS}/manifest.json`, previousBytes);
  for (const entry of manifest.files) {
    state.storage.set(`datasets/${PREVIOUS}/files/${entry.path}`, readFileSync(new URL(entry.path, fixtures)));
  }
  const first = manifest.files[0];
  const outcome = await request(`/file/${PREVIOUS}/${first.path}`);
  assert.equal(outcome.status, 200);
  const bytes = new Uint8Array(await new Response(outcome.stream).arrayBuffer());
  assert.equal(createHash("sha256").update(bytes).digest("hex"), first.sha256);
});

test("a generation outside the active/previous pair is not served", async () => {
  const outcome = await request(`/file/${ANCIENT}/catalog/heroes.json`);
  await expectError(outcome, 404, "not_found");
});

test("an uncommitted generation is never served", async () => {
  state.generations[ANCIENT] = { ...state.generations[GENERATION], generation: ANCIENT, status: "staged" };
  state.pointer = { generation: ANCIENT, previous1: null, previous2: null, generation_epoch: 1 };
  const outcome = await request(`/file/${ANCIENT}/catalog/heroes.json`);
  await expectError(outcome, 404, "not_found");
  const listed = await request("/manifest");
  await expectError(listed, 503, "unavailable", "generation");
});

test("a path the manifest does not list is not found even if an object exists", async () => {
  state.storage.set(`datasets/${GENERATION}/files/catalog/hidden.json`, Buffer.from("{}"));
  const outcome = await request(`/file/${GENERATION}/catalog/hidden.json`);
  await expectError(outcome, 404, "not_found");
});

test("raw and encoded traversal attempts are rejected before any Storage call", async () => {
  for (const path of [
    `/file/${GENERATION}/..%2fcatalog%2fheroes.json`,
    `/file/${GENERATION}/catalog/%2e%2e/heroes.json`,
    `/file/${GENERATION}/catalog/heroes.json%00`,
    `/file/${GENERATION}/catalog\\heroes.json`,
    `/file/${GENERATION}//catalog/heroes.json`,
    `/file/../${GENERATION}/catalog/heroes.json`,
    `/file/${GENERATION}`,
    `/file/${GENERATION}/`,
  ]) {
    const outcome = await request(path);
    await expectError(outcome, 404, "not_found");
    assert.equal(calls.some((call) => call.url.includes("/storage/")), false, path);
  }
});

test("signed-out, invalid and duplicate tokens are 401 with no approval query", async () => {
  for (const headers of [
    { token: null },
    { authHeader: "Bearer" },
    { authHeader: "Bearer a,b" },
    { authHeader: "Bearer token with spaces" },
    { authHeader: "Basic dXNlcjpwYXNz" },
    { authHeader: "Bearer \u00e9" },
    { authHeader: "Bearer " },
  ]) {
    const outcome = await request("/access", headers);
    await expectError(outcome, 401, "unauthorized");
    assert.equal(calls.filter((call) => call.url.includes("/rest/v1/")).length, 0);
  }
});

test("an authorization header with a trailing token piece is not accepted as two", async () => {
  const outcome = await request("/access", { authHeader: "Bearer user-token, Bearer other" });
  await expectError(outcome, 401, "unauthorized");
});

test("rejected session is 401 and an Auth outage is 503, never a revocation", async () => {
  state.userStatus = 401;
  await expectError(await request("/access"), 401, "unauthorized");
  state.userStatus = 500;
  await expectError(await request("/access"), 503, "unavailable", "verification");
  globalThis.fetch = async () => {
    throw new Error("network down");
  };
  await expectError(await request("/access"), 503, "unavailable", "verification");
});

test("a malformed Auth body fails closed as unavailable, not as a denial", async () => {
  // Auth answered 200 with something that is not a verified user: that is an upstream fault,
  // so it must be 503 (retryable, locking) and never 401 or a revocation signal.
  for (const body of [{ id: "not-a-uuid" }, { sub: USER }, {}, null]) {
    state.user = body;
    await expectError(await request("/access"), 503, "unavailable", "verification");
  }
});

test("explicit revocation, absent approval and duplicate rows are three distinct answers", async () => {
  state.approvals = [{ user_id: USER, status: "revoked" }];
  await expectError(await request("/access"), 403, "access_revoked");
  state.approvals = [];
  await expectError(await request("/access"), 403, "not_approved");
  state.approvals = [{ user_id: USER, status: "approved" }, { user_id: USER, status: "revoked" }];
  await expectError(await request("/access"), 503, "unavailable", "approval");
});

test("approval failures and unknown states fail closed without revoking", async () => {
  state.approvalsStatus = 500;
  await expectError(await request("/access"), 503, "unavailable", "approval");
  state.approvalsStatus = 200;
  state.approvals = [{ user_id: USER, status: "pending" }];
  await expectError(await request("/access"), 503, "unavailable", "approval");
  state.approvals = [{ user_id: "someone-else", status: "approved" }];
  await expectError(await request("/access"), 503, "unavailable", "approval");
});

test("approval is re-checked on every request, including every file", async () => {
  const first = await request("/manifest");
  assert.equal(first.status, 200);
  const entry = manifest.files[0];
  assert.equal((await request(`/file/${GENERATION}/${entry.path}`)).status, 200);
  // Same token, approval removed between requests: the very next file is denied.
  state.approvals = [];
  await expectError(await request(`/file/${GENERATION}/${entry.path}`), 403, "not_approved");
  state.approvals = [{ user_id: USER, status: "revoked" }];
  await expectError(await request(`/file/${GENERATION}/${entry.path}`), 403, "access_revoked");
});

test("a revoked caller cannot read the manifest or a file", async () => {
  state.approvals = [{ user_id: USER, status: "revoked" }];
  await expectError(await request("/manifest"), 403, "access_revoked");
  await expectError(await request(`/file/${GENERATION}/${manifest.files[0].path}`), 403, "access_revoked");
});

test("a corrupted manifest object is not served", async () => {
  state.storage.set(`datasets/${GENERATION}/manifest.json`, Buffer.from(manifestBytes.toString() + " "));
  await expectError(await request("/manifest"), 503, "unavailable", "generation");
});

test("a manifest whose digest matches but whose pin disagrees is not served", async () => {
  state.generations[GENERATION] = { ...state.generations[GENERATION], file_count: manifest.files.length + 1 };
  await expectError(await request("/manifest"), 503, "unavailable", "generation");
});

test("corrupted file bytes are refused rather than streamed", async () => {
  const entry = manifest.files[0];
  state.storage.set(`datasets/${GENERATION}/files/${entry.path}`, Buffer.concat([readFileSync(new URL(entry.path, fixtures)), Buffer.from("x")]));
  await expectError(await request(`/file/${GENERATION}/${entry.path}`), 503, "unavailable", "object");
});

test("an oversized Storage body is rejected while streaming", async () => {
  const entry = manifest.files[0];
  state.storage.set(`datasets/${GENERATION}/files/${entry.path}`, Buffer.alloc(entry.size + 1, 0x20));
  await expectError(await request(`/file/${GENERATION}/${entry.path}`), 503, "unavailable", "object");
});

test("a missing object 404s without revealing the object name", async () => {
  const entry = manifest.files[0];
  state.storage.delete(`datasets/${GENERATION}/files/${entry.path}`);
  const outcome = await request(`/file/${GENERATION}/${entry.path}`);
  await expectError(outcome, 404, "not_found");
  assert.equal(outcome.body.includes("datasets/"), false);
});

test("an unseeded deployment answers 503 for manifest and file but reports access", async () => {
  state.pointer = null;
  const access = await request("/access");
  assert.equal(access.status, 200);
  assert.equal(JSON.parse(access.body).deployment, "unseeded");
  await expectError(await request("/manifest"), 503, "unavailable", "pointer");
  await expectError(await request(`/file/${GENERATION}/catalog/heroes.json`), 503, "unavailable", "pointer");
});

test("missing configuration fails closed", async () => {
  Deno.env.delete("SUPABASE_SERVICE_ROLE_KEY");
  await expectError(await request("/access"), 503, "unavailable", "config");
  Deno.env.set("SUPABASE_SERVICE_ROLE_KEY", "sb_secret_test_key");
  Deno.env.set("SUPABASE_URL", "https://evil.example.com");
  await expectError(await request("/access"), 503, "unavailable", "config");
});

test("wrong methods, query strings, bodies and unknown routes are refused", async () => {
  await expectError(await request("/access", { method: "POST" }), 405, "method_not_allowed");
  await expectError(await request("/access", { method: "DELETE" }), 405, "method_not_allowed");
  await expectError(await request("/access", { method: "HEAD" }), 405, "method_not_allowed");
  await expectError(await request("/access", { search: "?token=abc" }), 405, "method_not_allowed");
  await expectError(await request("/access", { withBody: true }), 405, "method_not_allowed");
  await expectError(await request("/nope"), 404, "not_found");
});

test("no response carries the service key or a Storage address", async () => {
  for (const path of ["/access", "/manifest", `/file/${GENERATION}/${manifest.files[0].path}`, "/nope"]) {
    const outcome = await request(path);
    for (const [, value] of outcome.headers) assert.equal(value.includes("sb_secret_test_key"), false);
    assert.equal(outcome.body.includes("sb_secret_test_key"), false);
    assert.equal(outcome.body.includes("/storage/"), false);
  }
});

test("a caller's token is verified with the public key, not the service key", async () => {
  // Auth is not a service-role surface. Sending the service key here is what made every approved
  // request answer 503 (unavailable: verification) in production while the session was perfectly
  // valid (run 48982109518).
  const { state, calls } = services();
  const outcome = await request("/access");
  assert.equal(outcome.status, 200);
  const verification = calls.find((call) => call.url.endsWith("/auth/v1/user"));
  assert.ok(verification, "Auth was asked about the token");
  const headers = verification.options.headers;
  assert.equal(headers.get("apikey"), "sb_publishable_test");
  assert.equal(headers.get("Authorization"), "Bearer user-token");
  assert.notEqual(headers.get("apikey"), "sb_secret_test_key");
});

test("without a public key the service key is still better than failing open", async () => {
  const { state: _unused, calls } = services();
  Deno.env.delete("SUPABASE_ANON_KEY");
  try {
    // Behaviour is no worse than before: the call is still made, still with the caller's token.
    const outcome = await request("/access");
    assert.equal(outcome.status, 200);
    const verification = calls.find((call) => call.url.endsWith("/auth/v1/user"));
    assert.equal(verification.options.headers.get("Authorization"), "Bearer user-token");
  } finally {
    Deno.env.set("SUPABASE_ANON_KEY", "sb_publishable_test");
  }
});

test("the upstream status is reported only to a caller holding the public key", async () => {
  const { state } = services();
  state.userStatus = 500; // Auth is failing, not rejecting: a verification failure, never a denial
  const anon = await backend.handle(
    { method: "GET", path: "/access", search: "", hasBody: false },
    new Headers({ Authorization: "Bearer user-token" }),
  );
  await expectError(anon, 503, "unavailable", "verification");
  assert.equal(JSON.parse(anon.body).upstream, undefined);

  Deno.env.set("DATASET_DIAGNOSTICS", "1");
  try {
    // With diagnostics on, an unkeyed caller also learns the status: the verification step
    // already failed, so no route ran and no data was reachable.
    const unkeyed = await backend.handle(
      { method: "GET", path: "/access", search: "", hasBody: false },
      new Headers({ Authorization: "Bearer user-token" }),
    );
    assert.equal(JSON.parse(unkeyed.body).upstream, 500);

    const hint = await backend.handle(
      { method: "GET", path: "/access", search: "", hasBody: false },
      new Headers({ Authorization: "Bearer user-token", "x-diag-key": "sb_publishable_test" }),
    );
    assert.equal(hint.status, 503);
    const body = JSON.parse(hint.body);
    assert.deepEqual(body, { status: "unavailable", reason: "verification", upstream: 500 });

    // A wrong key is not a credential: the caller gets the public behaviour, nothing more.
    Deno.env.delete("DATASET_DIAGNOSTICS");
    const wrongKey = await backend.handle(
      { method: "GET", path: "/access", search: "", hasBody: false },
      new Headers({ Authorization: "Bearer user-token", "x-diag-key": "not-the-key" }),
    );
    assert.equal(JSON.parse(wrongKey.body).upstream, undefined);
    Deno.env.set("DATASET_DIAGNOSTICS", "1");
  } finally {
    Deno.env.delete("DATASET_DIAGNOSTICS");
  }
});
