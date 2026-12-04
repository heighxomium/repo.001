# Hero-ranking data implementation canvas

**Status:** design plan; no ranking data or app behavior changed yet.  
**Source target:** Rone Arena API, repository `ridwaanhall/rone-arena-api` at inspected commit `9fa5a03bae2f0036f8cb76930ca8602e5680cf7e`.  
**Requested slice:** all ranks, past 7 days.  
**Related research:** [`hero-ranking-source-audit.md`](hero-ranking-source-audit.md).

## Goal

Take the public Rone hero-rank data through one auditable pipeline, calculate a deterministic C–S+ meta/draft-priority rating, publish it as ready-to-use repository data, and let the app's existing version-check/download flow install that bundle. Keep core app use offline. Do not add a second runtime API client unless inspection of the stable build proves there is no existing bundle updater.

## Contract map (skill: producer → asset → consumer)

```text
Rone Arena API
  GET /api/heroes/rank?days=7&rank=all&...
      ↓ acquisition + validation
repository data producer (Python, pinned/configured source and scope)
      ↓ atomic, deterministic output
versioned hero-ranking asset + bundle manifest/checksum/attribution
      ↓ existing repository-version download flow
Android data updater → GameData → hero list/detail/meta UI
```

The current checked-out branch does not show the download flow described for the stable build (`AndroidManifest.xml` lacks `INTERNET`; `GameData` loads bundled assets). **Phase 0 must reconcile the exact stable-build updater and file contract first.** Reuse it if present; do not invent a parallel updater or assume its schema.

## Proposed data contract

Prefer a separate `hero_rankings.json` data file if the existing downloader supports versioned files. Otherwise embed equivalent metadata/records in its established ready-to-use bundle format. Do not silently change the existing `heroes.json` schema or require new fields from older bundles.

Root metadata should identify:

- `schemaVersion`, unique `datasetVersion`, and UTC `generatedAt`;
- provider name, API route, source repository/revision, attribution string, and license/terms notice;
- `rank: all`, `days: 7`, locale, calculator version, formula ID, and bucket definitions;
- `gamePatch` only when independently verified. Rone's documented rank response has no patch field, so otherwise leave it unknown/null;
- optional payload SHA-256 in the outer update manifest, not a self-referential hash inside the JSON.

Each hero row should use stable `heroId`, fractional `winRate`, `pickRate`, `banRate`, unrounded calculation value for deterministic sorting, display `score` (one decimal), `tier` (`C`, `B`, `A`, `S`, `S+`), `compositeRank`, and a separately named `winRateRank`. Do not call the API's win-rate sort position a composite rank. Do not write generated default statistics for missing source rows.

## Acquisition and normalization

1. Query the selected `days=7`, `rank=all` slice; request pages sequentially and continue until `data.total` is satisfied. Use the documented primary/mirror hosts, a descriptive User-Agent, a bounded timeout, response-size limits, and the provider's cache headers where available.
2. Validate the envelope (`code == 0`, `data.records` list, valid `data.total`) before parsing. Require each row to have a positive integer `main_heroid` and finite rates in `[0, 1]`; decimals are fractions (`0.506002` is 50.6002%). Reject malformed values rather than guessing percentage units.
3. Match source IDs against the current hero roster. Names are a cross-check only. Reject duplicate IDs, unknown IDs, or missing roster heroes by default; a deliberately reviewed unsupported-hero policy must be explicit, not a fallback that fabricates rates.
4. Handle 429/503 per the hosted terms and response. Respect `Retry-After`; if a 503 supplies an `alternative_endpoint`, validate and use that declared host. Bound retries and fail without replacing the last known-good bundle.
5. Write to a temporary file, validate the finished JSON and cross-file IDs, then atomically replace the output. Keep the previous published data available for rollback.

Do not poll the API on every app launch. The data is prepared off-device and included in the same repository bundle the app already checks for updates.

## Rating and rank calculation (proposed project rule)

The Rone endpoint supplies rates but no tier/score. Use a transparent 0–100 score with bounded contributions:

```text
clamp(x, lo, hi) = min(hi, max(lo, x))
winComponent  = 50 * clamp((winRate - 0.40) / 0.20, 0, 1)
banComponent  = 30 * clamp(banRate / 0.50, 0, 1)
pickComponent = 20 * clamp(pickRate / 0.05, 0, 1)
rawScore      = winComponent + banComponent + pickComponent
score         = round(rawScore, 1)
```

This deliberately floors the win-rate contribution at 40% and caps it at 60%; it also caps the ban- and pick-rate contributions at 50% and 5%. The clamps keep the total in `[0, 100]` even if a future source returns extreme but valid rates. This is a **project-defined bounded adaptation** of the 50/30/20 weights reproduced from the other candidate's code, not a score published by Rone; it agrees with that formula for win rates up to 60% and differs only above that point. It is a **meta/draft-priority index**, not an objective probability of winning or a causal hero-strength measure.

Tier the unrounded score with fixed non-percentile thresholds; merge D-level scores into the requested C floor instead of hiding heroes or forcing a balanced distribution:

- S+: `rawScore >= 75`
- S: `rawScore >= 60`
- A: `rawScore >= 45`
- B: `rawScore >= 30`
- C: otherwise

Sort composite rank by `rawScore DESC`, then `winRate DESC`, then `heroId ASC` for deterministic ties. Calculate win-rate rank separately as `winRate DESC`, then hero ID. Display score to one decimal only; the API has six-decimal rates but no match counts, so extra decimals would overstate statistical certainty. No sample-size floor or confidence interval is possible from this endpoint. The 40% contribution floor is not a minimum-sample rule.

The illustrative Sora OpenAPI example scores 62.1917 before display rounding (62.2, tier S) under this rule. This is a fixture transform check, not a live 7-day result. A live snapshot may have no S+ heroes; preserve the data distribution rather than inventing top-tier entries.

## Implementation phases

### Phase 0 — map the stable data-update contract (blocker)

- Locate the actual stable-build downloader, repository manifest, supported bundle filenames, schema/version checks, integrity validation, and rollback behavior.
- Compare that contract with this branch. Identify the smallest consumer change needed for the ranking asset.
- If the stable implementation cannot be located in this checkout, do not replace it from assumptions; obtain the exact stable source/build or file contract first.

### Phase 1 — pin and validate source data

- Add a Python acquisition module with typed records and injectable HTTP transport/base URL for tests. Keep provider parsing separate from rating math.
- Add checked-in fixtures from the documented OpenAPI shape and, when available, a sanitized live response captured by an allowed runner. The sandbox cannot call the hosted Rone domains, so live smoke validation must run in GitHub Actions or another permitted environment.
- Test pagination, envelope errors, 429, 503/failover, timeouts, fractional-rate validation, duplicates, roster drift, missing rows, and unknown heroes.

### Phase 2 — calculate and build ready-to-use data

- Implement the bounded scoring function as a pure function with boundary and tie-order tests.
- Generate a deterministic snapshot for all-ranks / 7-day data; include source/scope/calculator metadata and attribution.
- Compare full hero IDs and counts with the current roster. Validate the JSON with the general asset validator and add dedicated source/score checks.
- Keep source API responses out of app runtime and do not commit secrets or unnecessary raw source dumps.

### Phase 3 — integrate with existing bundle updater

- Add the ranking asset to the updater's manifest only after Phase 0 confirms its contract.
- Stage downloaded data, verify version/schema/hash and complete roster, then publish atomically; retain a last-known-good snapshot on parse, network, or integrity failures.
- Expose score/rank/tier and source date/scope in the relevant hero screens, with a visible Rone attribution and the caveat that rates have no sample counts.
- Preserve old bundle compatibility with optional/default parsing or an explicit schema migration.

### Phase 4 — refresh workflow and release checks

- Run the source refresh as a manual or reviewed scheduled job, not on every Android client launch. Validate first; publish only a complete, internally consistent snapshot.
- Pin the API/schema revision used by tests and record the fetch timestamp; do not infer a patch from the calendar date.
- Add CI tests for asset validation and score calculations. Keep a manual live smoke test separate from deterministic PR tests to avoid flaky builds/rate-limit use.

## Acceptance criteria

- A live, authorized Rone response for `rank=all`, `days=7` has been captured and its schema matches the repository contract; the OpenAPI example alone is not treated as live verification.
- Every imported hero maps by ID; missing/duplicate/unmatched IDs fail the update without modifying the last-good bundle.
- Decimal rates remain fractions end-to-end; display conversion is isolated to UI formatting.
- Scores are finite, bounded, reproducible; boundary, tier, tie, malformed, and compatibility tests pass.
- The data package records source, UTC snapshot time, scope, formula/calculator version, and required attribution; unknown patch/sample-count metadata stays unknown.
- The stable app's existing version-check/download path can install the ready bundle, continue offline, and fall back to its previous data on failure.
- Rone's hosted-use terms are satisfied: visible attribution, non-profit use, and written permission before any advertising/commercial use.

## Skill.md quality gates

- **Current use:** no schema changes reach `GameData` until the stable producer→bundle→consumer contract is verified; previous bundle defaults remain parseable.
- **Continuous future use:** pinned scope/version, bounded retries, atomic writes, complete-roster validation, last-known-good rollback, and no per-launch API dependency.
- **Contribution/reuse:** source parsing, score calculation, and bundle output are separate testable functions; validation plugs into the existing asset validator.
- **Future-proof:** schema/calculator versions and source provenance travel with the dataset; patch and unavailable sample-size facts are never guessed.
- **Flexibility/general use:** configurable host, rank, timeframe, and output path; no assumptions that the roster always has 133 heroes, while strict matching protects against drift.
