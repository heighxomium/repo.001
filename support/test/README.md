# `support/test/` — API study set

Purpose: committed, human-readable copies of the documented Rone Arena API
responses (`arena.fastapicloud.dev`, failing over to `arena.rone.dev`), for
studying endpoint shapes without a live call.

Contains: one JSON file per fetched endpoint, mirroring the API path —
`api/heroes/roster.json` is `GET /api/heroes`, `api/heroes/126/stats.json`
is `GET /api/heroes/126/stats`, and so on. The path is the route, not the
group: `api/academy/heroes/126/teammates.json` is
`GET /api/academy/heroes/126/teammates` — the Heroes router publishes no
`teammates` route, so the same file under `api/heroes/` would be a 404.
Academy files whose request needs query parameters record them in the
filename: `builds__lane_exp.json` is
`GET .../builds?lane=exp`, and `timeline__days7_lane_exp.json` is
`GET .../win-rate/timeline?days=7&lane=exp` (the timeline endpoint requires
both parameters).

Also here: `llms.txt`, the provider's own machine-readable endpoint index
(captured from `https://arena.rone.dev/llms.txt`, API version 1.9.7). It is the
map of every documented route and its doc page, which is what decided the
`api/` layout above. It is **not** written by the crawler — no script produces
it — so treat it as a captured reference document, not a generated dataset.

Do NOT put: app assets (they live under `app/src/main/assets/`) or
hand-edited data here. Every file under `api/` is generated — re-run
`python3 -m support.scripts.datasets/fetch_api_testdata.py --out test` instead of editing. The
crawl is **local-only**: the `fetch-testdata.yml` workflow that used to run it
on dispatch is gone, and no current workflow calls the crawler, so a refresh is
a deliberate local run whose diff you review and commit.

The crawl logs one numbered line per request (`[7] OK /api/heroes/rank?lang=en
-> api/heroes/rank.json`) plus section markers and end-of-run totals, and logs
`FAILED` with the path when a request errors — so a failed run names the
endpoint in its output. Add `-v` for the absolute write path, `-q` to keep
only warnings and errors. Offline coverage of the crawler itself is in
`support/scripts/tests/test_fetch_api_testdata.py`.

Refreshed: 2026-12-06 by the initial crawl (Suyou 126, Yu Zhong 95,
Julian 116, Lukas 127, Hirara 133). Provider terms: statistics and endpoint
content are the Rone Arena API's, fetched for study; see `support/docs/temp/history.md`
for the record of this crawl.
