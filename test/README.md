# test/ — API study set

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

Do NOT put: app assets (they live under `app/src/main/assets/`) or
hand-edited data here. Every file is generated — re-run
`python3 scripts/fetch_api_testdata.py --out test` (or dispatch the
**API study crawl** workflow, which commits the result when run from `main`)
instead of editing.

The crawl logs one numbered line per request (`[7] OK /api/heroes/rank?lang=en
-> api/heroes/rank.json`) plus section markers and end-of-run totals, and logs
`FAILED` with the path when a request errors — so a failed workflow run names
the endpoint in its log. Add `-v` for the absolute write path, `-q` to keep
only warnings and errors.

Refreshed: 2026-12-06 by the initial crawl (Suyou 126, Yu Zhong 95,
Julian 116, Lukas 127, Hirara 133). Provider terms: statistics and endpoint
content are the Rone Arena API's, fetched for study; see `docs/temp/history.md`
for the record of this crawl.
