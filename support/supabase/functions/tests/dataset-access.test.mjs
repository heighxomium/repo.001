import assert from "node:assert/strict";
import { before, afterEach, test } from "node:test";

let handler;
const originalFetch = globalThis.fetch;
const userId = "1409ff03-14fe-4be5-be44-ed71febe95ec";
globalThis.Deno = {
  env: { get: (name) => ({ SUPABASE_URL: "https://example.supabase.co", SUPABASE_SERVICE_ROLE_KEY: "admin-test-key" })[name] },
  serve: (fn) => { handler = fn; },
};
before(async () => { await import("../dataset-access/index.ts"); });
afterEach(() => { globalThis.fetch = originalFetch; });
const request = () => new Request("https://example.test/access", { headers: { Authorization: "Bearer user-token" } });
function services(rows) {
  let calls = 0;
  globalThis.fetch = async (url, options) => {
    calls++;
    assert.equal(options.redirect, "error");
    if (url.endsWith("/auth/v1/user")) {
      assert.equal(options.headers.Authorization, "Bearer user-token");
      return Response.json({ id: userId });
    }
    assert.equal(options.headers.Authorization, "Bearer admin-test-key");
    return Response.json(rows);
  };
  return () => calls;
}

test("signed-out request is denied with no upstream calls", async () => {
  const calls = services([]);
  const response = await handler(new Request("https://example.test/access"));
  assert.equal(response.status, 401);
  assert.match(response.headers.get("cache-control"), /no-store/);
  assert.equal(calls(), 0);
});

test("approved and revoked are distinct", async () => {
  services([{ user_id: userId, status: "approved" }]);
  let response = await handler(request());
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { status: "approved" });
  services([{ user_id: userId, status: "revoked" }]);
  response = await handler(request());
  assert.equal(response.status, 403);
  assert.deepEqual(await response.json(), { status: "access_revoked" });
});

test("missing row is not an explicit revocation", async () => {
  services([]);
  const response = await handler(request());
  assert.equal(response.status, 403);
  assert.deepEqual(await response.json(), { status: "not_approved" });
});

test("mismatched user and unknown status fail closed", async () => {
  services([{ user_id: "ffffffff-ffff-ffff-ffff-ffffffffffff", status: "revoked" }]);
  assert.equal((await handler(request())).status, 503);
  services([{ user_id: userId, status: "unexpected" }]);
  assert.equal((await handler(request())).status, 503);
});

test("invalid token and dependency errors do not imply revocation", async () => {
  globalThis.fetch = async () => new Response("", { status: 401 });
  let response = await handler(request());
  assert.equal(response.status, 401);
  globalThis.fetch = async () => { throw Error("unavailable"); };
  response = await handler(request());
  assert.equal(response.status, 503);
  assert.deepEqual(await response.json(), { status: "unavailable" });
});

test("non-GET is rejected", async () => {
  assert.equal((await handler(new Request("https://example.test", { method: "POST" }))).status, 405);
});
