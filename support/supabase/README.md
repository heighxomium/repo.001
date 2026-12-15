# `support/supabase/` — the backend as Supabase reads it

- `functions/` — the Edge functions (TypeScript on Deno): `account`, `dataset-access`,
  `dataset-delivery`, `dataset-test-download`, plus `_shared/` (the code they share) and `types/`.
- `migrations/` — the SQL, applied in filename order.
- `functions/tests/` — Node's test runner over the functions' pure parts, run by
  `.github/workflows/supabase.yml` on any change under `support/supabase/functions/**`.

**Why it is here and not at the repository root.** The root names what the repository *is* —
`app/`, `docs/`, `support/` — instead of listing its tools one by one. The pipeline, the backend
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
