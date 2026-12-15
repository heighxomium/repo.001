// Private dataset delivery endpoint (support/docs/temp/temp.rep.1212.md#archive-private-dataset-contract §6).
//
// Deployed with gateway JWT verification OFF: this function verifies the caller's token with
// Supabase Auth itself, then checks authoritative approval before doing anything, so a request
// can never reach the routes on an unverified or self-declared identity.
//
//   GET /dataset-delivery/access                  -> { schema_version, status: "approved" }
//   GET /dataset-delivery/manifest                -> { schema_version, generation, files[] }
//   GET /dataset-delivery/file/<generation>/<path> -> exact verified bytes
//
// TEST PHASE ONLY: signup is open and new accounts are auto-approved. Do not describe an email
// as verified and do not ship this policy.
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
