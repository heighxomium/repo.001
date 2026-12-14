// Account self-deletion (register P2.08).
//
// The app cannot delete an account itself: only the Auth admin API can, and that API needs the
// service-role key, which must never leave the server. So the client sends its own access token
// and this function decides whether the account that token belongs to is deleted.
//
// The caller is identified by asking GoTrue who the token belongs to (`GET /auth/v1/user` with the
// CALLER's Authorization header, never the service key). Only after that answer names a user does
// the service key make a single `DELETE /auth/v1/admin/users/{id}` call. There is no id in the
// request body and no way for a caller to name someone else's account: the only id used is the one
// the token proved.
//
// Deleting the auth user cascades to every row keyed on it (`dataset_access_approvals`,
// `dataset_access_test_phase`), so approval state cannot outlive the account. A 404 from the admin
// API means the account is already gone, which is the same end state, so it answers 200: the call
// is idempotent and a retry after a dropped response cannot fail forever.
//
// Responses are deliberately thin: `deleted`, `unauthorized`, `method_not_allowed`,
// `unavailable`. No account identifier, email or upstream message is echoed back, and nothing is
// cached.

const headers = {
  "Cache-Control": "no-store, private",
  "Content-Type": "application/json; charset=utf-8",
  "X-Content-Type-Options": "nosniff",
};
const reply = (status: number, code: string) =>
  new Response(JSON.stringify({ status: code }), { status, headers });
const uuid = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;

Deno.serve(async (req: Request) => {
  if (req.method !== "DELETE") return reply(405, "method_not_allowed");
  const authorization = req.headers.get("Authorization") || "";
  if (!/^Bearer [A-Za-z0-9._-]+$/.test(authorization)) return reply(401, "unauthorized");
  const url = Deno.env.get("SUPABASE_URL");
  const key = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
  if (!url || !key) return reply(503, "unavailable");
  try {
    const options = {
      cache: "no-store" as const,
      redirect: "error" as const,
      signal: AbortSignal.timeout(8000),
    };
    // 1. Whose token is this? Asked with the caller's own credential.
    const auth = await fetch(`${url}/auth/v1/user`, {
      ...options,
      headers: { apikey: key, Authorization: authorization, "Cache-Control": "no-cache" },
    });
    if (auth.status === 401 || auth.status === 403) return reply(401, "unauthorized");
    if (!auth.ok) return reply(503, "unavailable");
    const user = await auth.json();
    if (typeof user?.id !== "string" || !uuid.test(user.id)) return reply(503, "unavailable");
    // 2. Delete exactly that account. The service key travels only in this request's headers.
    const removal = await fetch(`${url}/auth/v1/admin/users/${user.id}`, {
      ...options,
      method: "DELETE",
      headers: { apikey: key, Authorization: `Bearer ${key}`, "Cache-Control": "no-cache" },
    });
    if (removal.status === 404) return reply(200, "deleted");
    if (!removal.ok) return reply(503, "unavailable");
    return reply(200, "deleted");
  } catch {
    return reply(503, "unavailable");
  }
});
