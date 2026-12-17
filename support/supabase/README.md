# `support/supabase/` — the backend as Supabase reads it

- `functions/` — the Edge functions (TypeScript on Deno): `account` and
  `dataset-delivery`, plus `_shared/` (the code they share) and `types/`.
- `migrations/` — the SQL, applied in filename order.
- `functions/tests/` — Node's test runner over the functions' pure parts, run by
  `.github/workflows/supabase.yml` on any change under `support/supabase/functions/**`.

**Why it is here and not at the repository root.** The root names what the repository *is* —
`app/`, `support/` — instead of listing its tools one by one. The pipeline, the backend
sources and the captured API set all live under `support/`.

**The consequence, stated plainly.** The Supabase CLI looks for `./supabase` in the current
directory, so from the repository root every CLI command needs `--workdir support`:

```bash
supabase --workdir support functions list
supabase --workdir support db push
```

No workflow here calls the CLI: deploying a function is
`python3 -m support.scripts.delivery.deploy_private_dataset` (it bundles `functions/dataset-delivery/`
and `_shared/`, then calls the Management API), and the migrations are applied through the dashboard
or the CLI form above. If the CLI is your habit, the flag is the entire difference.

## Storage retention rollout, monitoring, and rollback (`20261215190000_dataset_retention.sql`)

**Hard rule:** never delete Storage objects by deleting rows from `storage.objects`. Always let
`support/operations/dataset_recurring_cleanup.py` delete through the Storage API after
`dataset_gc_claim` locks the row and confirms it is outside `generation`, `previous1`, and
`previous2` and past the 7-day retired grace window (14 days minimum after initial retirement).

- **Audit trail:** `public.dataset_gc_events` is append-only (RLS enabled, `REVOKE ALL` from
  `PUBLIC`/`anon`/`authenticated`, `SELECT` only for `service_role`) and records `'retire'` and
  `'complete'` (with `objects_deleted`). `dataset_generations.retired_at` and non-null
  `gc_completed_at` are immutable via `dataset_gc_stamp_retirement`.
- **Partial-failure handling:** `run_cleanup_batch` isolates errors per candidate, logs
  `FAIL_PREFIX <generation>: <reason>`, continues to unrelated eligible prefixes, prints
  `GC_SUMMARY`, and exits `1` so the workflow summary surfaces every failure for retry next run.
- **Inspecting state (read-only):**
  - Export Storage inventory with `queries/dataset_retention_inventory.sql` for manual review of
    unregistered or staged prefixes (never auto-collected).
  - Inspect recent GC actions:
    `SELECT generation, action, actor, objects_deleted, created_at FROM public.dataset_gc_events ORDER BY id DESC LIMIT 50;`
  - Inspect pending/incomplete retired rows:
    `SELECT generation, status, committed_at, retired_at, gc_completed_at FROM public.dataset_generations WHERE status IN ('committed','retired') ORDER BY coalesce(retired_at, committed_at);`
- **Triage on `FAIL_PREFIX`:**
  - *Quiet window / recent object*: wait 24 hours; investigate if a retired prefix received writes.
  - *Incomplete deletion / objects remain*: re-run the retention workflow; remaining objects are
    re-listed and retried safely because `dataset_gc_complete` is called only after an empty listing.
  - *Completion refused*: inspect `dataset_active_generation` and `retired_at` — the generation
    may still be retained or within grace.
- **Rollout order:** (1) apply `20261215190000_dataset_retention.sql` in a non-production Postgres /
  Supabase branch and verify Storage API behavior; (2) confirm `private-dataset-publish`
  protection rules and monitoring owner; (3) apply to production and trigger one supervised
  `cleanup-retention` dispatch before relying on the daily `21 4 * * *` schedule.
- **Rollback:** disable or pause the `retention` schedule in `.github/workflows/supabase.yml`, or
  revoke `EXECUTE` on `public.dataset_gc_candidates()`, `public.dataset_gc_claim(text)`, and
  `public.dataset_gc_complete(text, integer)` from `service_role`. Existing active/previous pointers
  and `dataset_gc_events` remain intact.
