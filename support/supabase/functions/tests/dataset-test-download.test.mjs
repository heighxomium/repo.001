import assert from "node:assert/strict";
import { before, afterEach, test } from "node:test";

let handler;
const originalFetch = globalThis.fetch;
globalThis.Deno = {
  env: { get: (key) => ({ SUPABASE_URL: "https://example.supabase.co", SUPABASE_SERVICE_ROLE_KEY: "test-key" })[key] },
  serve: (fn) => { handler = fn; },
};
before(async () => { await import("../dataset-test-download/index.ts"); });
afterEach(() => { globalThis.fetch = originalFetch; });

function mockServices({ approved = true, objectBytes = new Uint8Array([1]), declaredLength } = {}) {
  let calls = 0;
  globalThis.fetch = async (url) => {
    calls++;
    if (url.endsWith("/auth/v1/user")) {
      return Response.json({ id: "1409ff03-14fe-4be5-be44-ed71febe95ec" });
    }
    if (url.includes("/rest/v1/")) {
      return Response.json(approved ? [{ user_id: "1409ff03-14fe-4be5-be44-ed71febe95ec" }] : []);
    }
    if (url.includes("/storage/v1/")) {
      return new Response(objectBytes, { headers: declaredLength === undefined ? {} : { "Content-Length": declaredLength } });
    }
    throw new Error("unexpected endpoint");
  };
  return () => calls;
}
const request = () => new Request("https://example.test/function", { headers: { Authorization: "Bearer user-token" } });

test("missing session is rejected without contacting upstream", async () => {
  const calls = mockServices();
  const response = await handler(new Request("https://example.test/function"));
  assert.equal(response.status, 401);
  assert.equal(calls(), 0);
  assert.match(response.headers.get("cache-control"), /no-store/);
});

test("approved session returns a bounded object with no-store", async () => {
  mockServices({ objectBytes: new Uint8Array([10, 20]) });
  const response = await handler(request());
  assert.equal(response.status, 200);
  assert.match(response.headers.get("cache-control"), /no-store/);
  assert.deepEqual(new Uint8Array(await response.arrayBuffer()), new Uint8Array([10, 20]));
});

test("unapproved session is denied without reading Storage", async () => {
  const calls = mockServices({ approved: false });
  assert.equal((await handler(request())).status, 403);
  assert.equal(calls(), 2);
});

test("objects exceeding limit are refused even without Content-Length", async () => {
  mockServices({ objectBytes: new Uint8Array(1024 * 1024 + 1) });
  assert.equal((await handler(request())).status, 503);
});

test("oversized declared length is rejected", async () => {
  mockServices({ objectBytes: new Uint8Array([1]), declaredLength: "1048577" });
  assert.equal((await handler(request())).status, 503);
});

test("upstream failure fails closed", async () => {
  globalThis.fetch = async () => { throw new Error("network"); };
  assert.equal((await handler(request())).status, 503);
});

test("rejected token cannot reach approval or Storage", async () => {
  let calls = 0;
  globalThis.fetch = async () => { calls++; return new Response("unauthorized", { status: 401 }); };
  assert.equal((await handler(request())).status, 401);
  assert.equal(calls, 1);
});

test("limit is enforced across multiple stream chunks", async () => {
  const stream = new ReadableStream({
    start(controller) {
      controller.enqueue(new Uint8Array(800_000));
      controller.enqueue(new Uint8Array(300_000));
      controller.close();
    },
  });
  globalThis.fetch = async (url) => {
    if (url.endsWith("/auth/v1/user")) return Response.json({ id: "1409ff03-14fe-4be5-be44-ed71febe95ec" });
    if (url.includes("/rest/v1/")) return Response.json([{ user_id: "1409ff03-14fe-4be5-be44-ed71febe95ec" }]);
    return new Response(stream);
  };
  assert.equal((await handler(request())).status, 503);
});
