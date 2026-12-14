import assert from "node:assert/strict";
import { before, afterEach, test } from "node:test";

let handler;
const originalFetch = globalThis.fetch;
const userId = "1409ff03-14fe-4be5-be44-ed71febe95ec";
const otherId = "0b7f2c5e-6a3d-4f31-9c88-2f5d0f9a1b44";
const env = { SUPABASE_URL: "https://example.supabase.co", SUPABASE_SERVICE_ROLE_KEY: "admin-test-key" };
globalThis.Deno = {
  env: { get: (name) => env[name] },
  serve: (fn) => { handler = fn; },
};
before(async () => { await import("../account/index.ts"); });
afterEach(() => { globalThis.fetch = originalFetch; });

const request = (method = "DELETE", headers = { Authorization: "Bearer user-token" }, body) =>
  new Request("https://example.test/account", { method, headers, body });

/** Two upstream calls, in order: identify the caller, then delete that account. */
function services({ user = { id: userId, status: 200 }, removal = { status: 200 } } = {}) {
  const calls = [];
  globalThis.fetch = async (url, options) => {
    calls.push({ url, options });
    assert.equal(options.redirect, "error");
    assert.equal(options.cache, "no-store");
    if (url.endsWith("/auth/v1/user")) {
      return user.status === 200 ? Response.json({ id: user.id }) : new Response("", { status: user.status });
    }
    assert.match(url, /\/auth\/v1\/admin\/users\//);
    return new Response("", { status: removal.status });
  };
  return calls;
}

test("only DELETE is served, and nothing upstream runs otherwise", async () => {
  const calls = services();
  for (const method of ["GET", "POST", "PUT", "PATCH"]) {
    const response = await handler(request(method));
    assert.equal(response.status, 405);
    assert.deepEqual(await response.json(), { status: "method_not_allowed" });
  }
  assert.equal(calls.length, 0);
});

test("a request without a bearer token never reaches the admin API", async () => {
  const calls = services();
  for (const headers of [{}, { Authorization: "Basic abc" }, { Authorization: "Bearer " }]) {
    const response = await handler(request("DELETE", headers));
    assert.equal(response.status, 401);
    assert.deepEqual(await response.json(), { status: "unauthorized" });
  }
  assert.equal(calls.length, 0);
});

test("the caller's own token decides which account is deleted", async () => {
  // A body naming someone else is ignored: the id comes from the verified token, not the request.
  const calls = services();
  const response = await handler(request("DELETE", { Authorization: "Bearer user-token" }, JSON.stringify({ user_id: otherId })));
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { status: "deleted" });
  assert.equal(response.headers.get("cache-control"), "no-store, private");
  assert.equal(response.headers.get("x-content-type-options"), "nosniff");
  assert.equal(calls.length, 2);
  assert.equal(calls[0].url, "https://example.supabase.co/auth/v1/user");
  assert.equal(calls[0].options.headers.Authorization, "Bearer user-token");
  assert.equal(calls[1].url, `https://example.supabase.co/auth/v1/admin/users/${userId}`);
  assert.equal(calls[1].options.method, "DELETE");
  assert.equal(calls[1].options.headers.Authorization, "Bearer admin-test-key");
});

test("an expired or forged token is refused before any deletion", async () => {
  const calls = services({ user: { status: 401 } });
  const response = await handler(request());
  assert.equal(response.status, 401);
  assert.deepEqual(await response.json(), { status: "unauthorized" });
  assert.equal(calls.length, 1);
});

test("an upstream identity failure is unavailable, never a deletion", async () => {
  for (const status of [302, 500]) {
    const calls = services({ user: { status } });
    const response = await handler(request());
    assert.equal(response.status, 503);
    assert.deepEqual(await response.json(), { status: "unavailable" });
    assert.equal(calls.length, 1);
  }
});

test("an identity body that is not a user is refused", async () => {
  const calls = services({ user: { id: "not-a-uuid" } });
  const response = await handler(request());
  assert.equal(response.status, 503);
  assert.equal(calls.length, 1);
});

test("deleting an account that is already gone still succeeds", async () => {
  services({ removal: { status: 404 } });
  const response = await handler(request());
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { status: "deleted" });
});

test("a failed deletion stays unavailable so the client does not claim the account is gone", async () => {
  for (const status of [401, 500]) {
    services({ removal: { status } });
    const response = await handler(request());
    assert.equal(response.status, 503);
    assert.deepEqual(await response.json(), { status: "unavailable" });
  }
});

test("network faults and missing configuration are unavailable, not a crash", async () => {
  globalThis.fetch = async () => { throw new Error("offline"); };
  let response = await handler(request());
  assert.equal(response.status, 503);
  assert.deepEqual(await response.json(), { status: "unavailable" });
  const saved = env.SUPABASE_SERVICE_ROLE_KEY;
  delete env.SUPABASE_SERVICE_ROLE_KEY;
  try {
    response = await handler(request());
    assert.equal(response.status, 503);
    assert.deepEqual(await response.json(), { status: "unavailable" });
  } finally {
    env.SUPABASE_SERVICE_ROLE_KEY = saved;
  }
});
