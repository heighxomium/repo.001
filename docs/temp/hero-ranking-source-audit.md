# Hero-ranking source audit — 2026-12-04

## Scope selected so far

- Requested slice: **all ranks, past 7 days**.
- **Selected data provider:** Rone Arena API (`ridwaanhall/rone-arena-api`). Its endpoint has not been called live from this environment; treat its GitHub OpenAPI example as schema evidence only. The user confirms free non-profit distribution with no ads, fitting the hosted-use terms; visible attribution must still be shown.
- Requested slice: all ranks, past 7 days. No provider data has been written into `heroes.json` or shipped as a new runtime asset in this step.

## Selected data source: Rone Arena API

Repository: [ridwaanhall/rone-arena-api](https://github.com/ridwaanhall/rone-arena-api), BSD-3-Clause for its source code. Source revision inspected: [`9fa5a03bae2f0036f8cb76930ca8602e5680cf7e`](https://github.com/ridwaanhall/rone-arena-api/commit/9fa5a03bae2f0036f8cb76930ca8602e5680cf7e), committed 2026-12-03. The [README](https://github.com/ridwaanhall/rone-arena-api/blob/9fa5a03bae2f0036f8cb76930ca8602e5680cf7e/README.md) documents the public API and states that the live service is unofficial/community-maintained; the [hero router](https://github.com/ridwaanhall/rone-arena-api/blob/9fa5a03bae2f0036f8cb76930ca8602e5680cf7e/src/app/api/routers/heroes.py) defines the endpoint and OpenAPI example. The [Hosted API Terms](https://github.com/ridwaanhall/rone-arena-api/blob/9fa5a03bae2f0036f8cb76930ca8602e5680cf7e/HOSTED_API_TERMS.md) are separate from the code license: visible attribution is required; free, non-profit community use is allowed; advertising or commercial use needs written permission. The app's distribution/use must be checked against those terms before shipping its data.

The repo documents this endpoint:

```text
GET /api/heroes/rank?days=7&rank=all&sort_field=win_rate&sort_order=desc&size=1000&index=1&lang=en
```

The README lists `https://arena.rone.dev/api` as mirror and `https://arena.fastapicloud.dev/api` as primary host for the same code/data. No API key is needed for public endpoints. The documented rank values are `all`, `epic`, `legend`, `mythic`, `honor`, and `glory`; days are `1`, `3`, `7`, `15`, and `30`. The service terms state a limit of 50 requests per 10 seconds, a typical public-data cache lifetime of 300 seconds, and describe a 503 high-traffic failover response.

**Access limitation:** I did not send a request to either live host; this environment permits outbound access to GitHub and selected package registries, not `arena.rone.dev` or `arena.fastapicloud.dev`. The following sample is the endpoint's OpenAPI example in the pinned GitHub source, not a newly fetched live response:

```json
{
  "code": 0,
  "message": "OK",
  "data": {
    "records": [{
      "data": {
        "main_hero": {"data": {"name": "Sora"}},
        "main_hero_appearance_rate": 0.014228,
        "main_hero_ban_rate": 0.834702,
        "main_hero_win_rate": 0.506002,
        "main_heroid": 131
      }
    }],
    "total": 132
  }
}
```

Mapping for a ranking importer:

- `data.records[*].data.main_heroid` → stable local hero ID (must match; never fall back to name if an ID is present but invalid).
- `data.records[*].data.main_hero.data.name` → display-name cross-check.
- `main_hero_win_rate`, `main_hero_appearance_rate`, and `main_hero_ban_rate` → win/pick/ban rates as **0–1 fractions**. The sample's `0.506002` means 50.6002%.
- `data.total` and `index`/`size` → pagination completeness checks. Aggregate all pages and require exactly one row per expected local hero ID before writing a snapshot.

The API returns metrics, not `meta_score`, tier, or a composite rank. Its `sort_field` only accepts `pick_rate`, `ban_rate`, or `win_rate`; the composite order must be calculated locally after collecting the complete selected slice. Applying the now-verified `achedon12/mlbb` reference method to the OpenAPI Sora example (win 50.6002%, ban 83.4702%, pick 1.4228%) gives raw score 71.46775, displayed score 71.47, adjusted score 71.36, and tier S+. It is not fragile by the reference heuristic. This is a transform check against an illustrative fixture, not proof of current live data.

## Additional candidate: MLBB Meta Analyser

This is the existing primary source documented for matchup relationships in `docs/main/links.md`. It publishes processed rank slices and a CSV through GitHub. It is an independent third-party project; its README says its statistics are derived from Moonton GMS, but that claim is not independently verified here.

Pinned source revision: `3ed8eb608e82fd56fbbcf2cd77422f004da4514a` (reported generated time: `2026-12-04 03:00:43 UTC`).

- Full-precision slice: [`data/processed/ranks/all_7d.json`](https://github.com/lnsdeep/MLBB-Meta-Analyser/blob/3ed8eb608e82fd56fbbcf2cd77422f004da4514a/data/processed/ranks/all_7d.json), blob `4807bcea2882a03b740e356f2a12e6bfafc66a89`.
- Tabular export: [`data/exports/mlbb_meta_latest.csv`](https://github.com/lnsdeep/MLBB-Meta-Analyser/blob/3ed8eb608e82fd56fbbcf2cd77422f004da4514a/data/exports/mlbb_meta_latest.csv), blob `69e2ebc494528b347c8a909f64aadc1a03cfb7da`.
- Provider calculation: [`scraper/parser.py`](https://github.com/lnsdeep/MLBB-Meta-Analyser/blob/3ed8eb608e82fd56fbbcf2cd77422f004da4514a/scraper/parser.py), `calculate_meta_score`.

### Data-shape checks

The `all_7d.json` slice has 133 records, one per hero ID in the app's current 133-hero roster. There are no duplicate IDs, unmatched IDs, or missing app hero IDs in that slice. Every row includes full-precision win, pick, and ban rates, a provider score, a provider tier, and a provider `ranking` field.

Important distinction: provider `ranking` is assigned after sorting by **win rate**, not by `meta_score`. A consumer that wants a composite-strength ranking must sort by `meta_score` independently and must not label the provider's win-rate position as a composite rank.

### Provider score reproduced

The published provider function takes rates as fractions from 0 to 1 and computes:

```text
win_component  = max(0, (win_rate - 0.40) / 0.20) * 50
ban_component  = min(1, ban_rate / 0.50) * 30
pick_component = min(1, pick_rate / 0.05) * 20
meta_score     = round(win_component + ban_component + pick_component, 1)
```

Its tier thresholds are `S+ >= 75`, `S >= 60`, `A >= 45`, `B >= 30`, `C >= 20`, and `D < 20`. Recomputing from the full-precision `all_7d.json` rates reproduces the score and tier for **all 133/133 records**. Recomputing from the CSV's percentage columns does not always reproduce its score because those displayed rates are rounded to two decimal places; use the full-precision JSON or the published `meta_score` rather than recomputing from rounded CSV percentages.

For the inspected MLBB Meta Analyser all-ranks / 7-day snapshot, its distribution is: **S+ 0, S 6, A 10, B 43, C 59, D 15**. Do not manufacture S+ heroes to force a distribution. This distribution is specific to that candidate, not Rone. The current project method instead follows the separate `achedon12/mlbb` calculation reference.

### Computation reference verified

The user designated [`achedon12/mlbb`](https://github.com/achedon12/mlbb) as a **ranking-computation reference**, not as the selected live data provider. At `develop` HEAD [`66d14898cde5e7d44ebe4ce0d80a955c3e56cfd4`](https://github.com/achedon12/mlbb/commit/66d14898cde5e7d44ebe4ce0d80a955c3e56cfd4), `src/lib/tier-list.ts` implements `score = winRate + 0.25 * banRate`, with tiers S+ >= 56, S >= 53, A >= 50.5, B >= 48, else C. Pick rate does not enter the raw score. It shrinks win rate toward 50 using `50 + (winRate - 50) * pickRate / (pickRate + 0.3)`; a record is fragile if pick rate < 0.3 or the shrinkage changes win rate by at least 2 percentage points. Tier uses unrounded score; exported score and adjusted score are rounded to two decimals. Within each tier, reliable entries sort first, then adjusted score descending, then raw displayed score descending. Unit tests in `tests/unit/tier-list-confidence.test.ts` cover these behaviors and leader selection.

The repository's `LICENSE` contains an MIT license for its code/text, but explicitly excludes game datasets and visual assets. It must not be treated as permission to reuse the repository's data. The verified method supersedes the provisional 50/30/20 proposal described in earlier audit notes; implementation guidance is in [`hero-ranking-implementation-canvas.md`](hero-ranking-implementation-canvas.md).


## Precision and provenance limits

- Rates are reported to six decimal places in the processed JSON, but the source contains no match-count/sample-size field. Decimal precision is not statistical certainty: confidence intervals, shrinkage, and significance cannot be calculated reliably from this export alone.
- The CSV and rank JSON do not carry an explicit game-patch field. The generation timestamp alone does not prove which live patch each match belongs to. Do not label a generated snapshot with a patch until a reliable source establishes that mapping.
- The GitHub repository API reports no repository license metadata (`license: null`). Its README claims MIT for project code, but data licensing/redistribution terms are not explicit in the metadata inspected. Do not copy provider code or redistribute the raw snapshot until the applicable license/terms are confirmed; this audit only records the public schema, formula, and validation results.

## Integration contract observation

The checked-out app source currently loads bundled assets through `GameData` and has no visible remote-data updater: `AndroidManifest.xml` does not request `INTERNET`, `GameData` has no network repository, and the code search did not find the previously described new-version/data-download flow. This conflicts with the stated behavior of the stable build. Before wiring a generated ranking asset into an update package, reconcile the active stable-build implementation with this branch so the producer and downloader agree on the ready-to-use file format, version manifest, integrity checks, and rollback behavior.

## Remaining implementation decisions

Rone is now the user-selected data provider; `achedon12/mlbb` is solely the user-designated calculation reference. The current bundled tier snapshot remains MLBBDex-sourced. The offline Rone producer and reference-based calculator live in `scripts/build_hero_rankings.py`, with tests in `scripts/test_build_hero_rankings.py`. `.github/workflows/update-dataset.yml` runs tests on pushes and PRs; manual dispatch from `main` fetches, builds, validates, and commits directly to `main` after checks pass. A live snapshot successfully passed production validation and was merged in PR #34. Visible Rone attribution still needs app/UI exposure. App integration and the repository-hosted version-check/download path remain unimplemented because this checkout does not contain that updater contract. Do not add an Android network fetch path unless that integration review establishes it as necessary.
