// Test-only fixed-object endpoint. Never accept a bucket, path, or user ID from the caller.
const headers = { "Cache-Control": "no-store, private", "Content-Type": "text/plain; charset=utf-8", "X-Content-Type-Options": "nosniff" };
const reply = (message: string, status: number) => new Response(message, { status, headers });

Deno.serve(async (req: Request) => {
  if (req.method !== "GET") return reply("Method not allowed", 405);
  const authorization = req.headers.get("Authorization") || "";
  if (!/^Bearer [A-Za-z0-9._-]+$/.test(authorization)) return reply("Unauthorized", 401);
  const url = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !key) return reply("Service unavailable", 503);
  try {
    // Auth verifies the supplied token; never trust a decoded, unverified JWT.
    const userResponse = await fetch(`${url}/auth/v1/user`, {
      headers: { apikey: key, Authorization: authorization, "Cache-Control": "no-cache" },
      cache: "no-store", redirect: "error",
    });
    if (userResponse.status === 401 || userResponse.status === 403) return reply("Unauthorized", 401);
    if (!userResponse.ok) return reply("Service unavailable", 503);
    const user = await userResponse.json();
    if (typeof user.id !== "string" || !/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(user.id)) {
      return reply("Unauthorized", 401);
    }
    const admin = { apikey: key, Authorization: `Bearer ${key}`, "Cache-Control": "no-cache" };
    const approval = await fetch(`${url}/rest/v1/dataset_test_approvals?select=user_id&user_id=eq.${user.id}`, {
      headers: admin, cache: "no-store", redirect: "error",
    });
    if (!approval.ok) return reply("Service unavailable", 503);
    const rows = await approval.json();
    if (!Array.isArray(rows)) return reply("Service unavailable", 503);
    if (!rows.some((row: { user_id?: string }) => row.user_id === user.id)) return reply("Forbidden", 403);
    const object = await fetch(`${url}/storage/v1/object/authenticated/default/test.txt?request=${crypto.randomUUID()}`, {
      headers: admin, cache: "no-store", redirect: "error",
    });
    if (!object.ok) return reply("Service unavailable", 503);
    // This endpoint is only for the tiny test object, not production datasets.
    const limit = 1024 * 1024;
    const declaredLength = object.headers.get("content-length");
    if (declaredLength && (!/^[0-9]+$/.test(declaredLength) || Number(declaredLength) > limit)) {
      await object.body?.cancel();
      return reply("Service unavailable", 503);
    }
    if (!object.body) return reply("Service unavailable", 503);
    const reader = object.body.getReader();
    const chunks: Uint8Array[] = [];
    let total = 0;
    try {
      while (true) {
        const { value, done } = await reader.read();
        if (done) break;
        total += value.byteLength;
        if (total > limit) {
          await reader.cancel();
          return reply("Service unavailable", 503);
        }
        chunks.push(value);
      }
    } finally {
      reader.releaseLock();
    }
    if (!total) return reply("Service unavailable", 503);
    const bytes = new Uint8Array(total);
    let offset = 0;
    for (const chunk of chunks) {
      bytes.set(chunk, offset);
      offset += chunk.byteLength;
    }
    return new Response(bytes, { status: 200, headers });
  } catch {
    return reply("Service unavailable", 503);
  }
});
