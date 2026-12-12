// Temporary test-phase authorization endpoint. Not a production signup policy.
// Authentication is independently verified by Supabase Auth on every request.
const headers = { "Cache-Control": "no-store, private", "Content-Type": "application/json; charset=utf-8", "X-Content-Type-Options": "nosniff" };
const reply = (status: number, code: string) => new Response(JSON.stringify({ status: code }), { status, headers });
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

Deno.serve(async (req: Request) => {
  if (req.method !== "GET") return reply(405, "method_not_allowed");
  const authorization = req.headers.get("Authorization") || "";
  if (!/^Bearer [A-Za-z0-9._-]+$/.test(authorization)) return reply(401, "unauthorized");
  const url = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !key) return reply(503, "unavailable");
  try {
    const options = { cache: "no-store" as const, redirect: "error" as const, signal: AbortSignal.timeout(8000) };
    const auth = await fetch(`${url}/auth/v1/user`, {
      ...options, headers: { apikey: key, Authorization: authorization, "Cache-Control": "no-cache" },
    });
    if (auth.status === 401 || auth.status === 403) return reply(401, "unauthorized");
    if (!auth.ok) return reply(503, "unavailable");
    const user = await auth.json();
    if (typeof user.id !== "string" || !uuid.test(user.id)) return reply(503, "unavailable");
    const result = await fetch(`${url}/rest/v1/dataset_access_test_phase?select=user_id,status&user_id=eq.${user.id}`, {
      ...options, signal: AbortSignal.timeout(8000),
      headers: { apikey: key, Authorization: `Bearer ${key}`, "Cache-Control": "no-cache" },
    });
    if (!result.ok) return reply(503, "unavailable");
    const rows = await result.json();
    if (!Array.isArray(rows) || rows.length > 1) return reply(503, "unavailable");
    if (rows.length === 0) return reply(403, "not_approved");
    if (rows[0]?.user_id !== user.id) return reply(503, "unavailable");
    if (rows[0]?.status === "revoked") return reply(403, "access_revoked");
    if (rows[0]?.status === "approved") return reply(200, "approved");
    return reply(503, "unavailable");
  } catch {
    return reply(503, "unavailable");
  }
});
