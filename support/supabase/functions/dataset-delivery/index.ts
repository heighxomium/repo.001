// Private dataset delivery endpoint (support/docs/temp/history.md#archive-private-dataset-contract §6).
//
// Deployed with gateway JWT verification OFF: this function verifies the caller's token with
// Supabase Auth itself, then checks authoritative approval before doing anything, so a request
// can never reach the routes on an unverified or self-declared identity.
//
//   GET /dataset-delivery/access                  -> { schema_version, status: "approved" }
//   GET /dataset-delivery/manifest                -> { schema_version, generation, files[] }
//   GET /dataset-delivery/file/<generation>/<path> -> exact verified bytes
//
// Sign-up is open but approval is not automatic: the confirm-time trigger (migration
// 20261216000000) writes an approval row only once the address is confirmed through its emailed
// link, so an unapproved or unconfirmed account is refused here with 403.
import { handle } from "../_shared/backend.ts";

/** The request path relative to this function's mount point, untouched and undecoded. */
function relativePath(request: Request): { path: string; search: string } {
  const url = new URL(request.url);
  // Supabase mounts the function at /functions/v1/<slug>; local testing may mount it at /<slug>.
  const marker = "/dataset-delivery";
  const index = url.pathname.indexOf(marker);
  const path = index >= 0 ? url.pathname.slice(index + marker.length) : url.pathname;
  return { path: path === "" ? "/" : path, search: url.search };
}

Deno.serve(async (request: Request) => {
  const { path, search } = relativePath(request);
  const outcome = await handle(
    {
      method: request.method,
      path,
      search,
      hasBody: request.body !== null,
    },
    request.headers,
  );
  if (outcome.stream) {
    return new Response(outcome.stream, {
      status: outcome.status,
      headers: outcome.headers,
    });
  }
  return new Response(outcome.body, { status: outcome.status, headers: outcome.headers });
});
