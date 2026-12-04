# Hero-ranking data implementation canvas

**Status:** Python Rone importer/calculator, offline tests, and a manual repository-update workflow are implemented. Pushes and PRs run tests; only `workflow_dispatch` fetches Rone and commits a validated asset to the selected branch. No live snapshot has yet been generated, and the app's version-check/download integration remains unimplemented. The user confirms free non-profit distribution with no ads; visible attribution is required.
**Selected data source:** Rone Arena API, repository `ridwaanhall/rone-arena-api` at inspected commit `9fa5a03bae2f0036f8cb76930ca8602e5680cf7e`; the user confirms free non-profit/no-ads use, with attribution required.
**Requested slice:** all ranks, past 7 days.  
**Related research:** [`hero-ranking-source-audit.md`](hero-ranking-source-audit.md).

## Goal

Take the selected Rone all-ranks / past-7-days hero rates through one auditable pipeline, calculate a deterministic C–S+ meta/draft-priority rating using the verified reference method, publish ready-to-use repository data, and let the app's existing version-check/download flow install that bundle. Rone live data is not yet verified and hosted-use terms must be satisfied before publishing it. Keep core app use offline. Do not add a second runtime API client unless inspection of the stable build proves there is no existing bundle updater.

## Contract map (skill: producer → asset → consumer)

```text
Rone Arena API (selected provider; live verification pending)
  all-ranks / 7-day hero-rank request
      ↓ acquisition + validation
repository data producer (Python, pinned/configured source and scope)
      ↓ atomic, deterministic output
versioned hero-ranking asset + bundle manifest/checksum/attribution
      ↓ existing repository-version download flow
Android data updater → GameData → hero list/detail/meta UI
```

The checked-out branch does not contain the described data-download flow (`AndroidManifest.xml` lacks `INTERNET`; `GameData` loads bundled assets). **Phase 0 remains a blocker for app integration:** reconcile the stable-build updater and file contract before adding runtime networking or an asset consumer. Reuse it if present; do not invent a parallel updater or assume its schema.

## Proposed data contract

Prefer a separate `hero_rankings.json` data file if the existing downloader supports versioned files. Otherwise embed equivalent metadata/records in its established ready-to-use bundle format. Do not silently change the existing `heroes.json` schema or require new fields from older bundles.

Root metadata should identify:

- `schemaVersion`, unique `version`, and UTC `generatedAt`;
- provider name, API route, source repository/revision, attribution string, and license/terms notice;
- `rank: all`, `days: 7`, locale, calculator version, formula ID, and bucket definitions;
- `gamePatch` only when independently verified. Rone's documented rank response has no patch field, so otherwise leave it unknown/null;
- optional payload SHA-256 in the outer update manifest, not a self-referential hash inside the JSON.

Each hero row should use stable `heroId`, fractional `winRate`, `pickRate`, `banRate`, `score` (reference score rounded to two decimal places), `adjustedScore` (two decimals, for within-tier ordering), `lowSample`, `tier` (`C`, `B`, `A`, `S`, `S+`), `compositeRank`, and a separately named `winRateRank`. Calculate tiers from the unrounded raw score; do not round before tier comparison. Store thresholds and reliability heuristics through `formulaId`/`calculatorVersion`; do not duplicate constants inconsistently per row. Do not call the API's win-rate sort position a composite rank. Do not write generated default statistics for missing source rows.

## Acquisition and normalization

1. Query the selected `days=7`, `rank=all` slice; request pages sequentially and continue until `data.total` is satisfied. Use the documented primary/mirror hosts, a descriptive User-Agent, a bounded timeout, response-size limits, and the provider's cache headers where available.
2. Validate the envelope (`code == 0`, `data.records` list, valid `data.total`) before parsing. Require each row to have a positive integer `main_heroid` and finite rates in `[0, 1]`; decimals are fractions (`0.506002` is 50.6002%). Reject malformed values rather than guessing percentage units.
3. Match source IDs against the current hero roster. Names are a cross-check only. Reject duplicate IDs, unknown IDs, or missing roster heroes by default; a deliberately reviewed unsupported-hero policy must be explicit, not a fallback that fabricates rates.
4. Handle 429/503 per the hosted terms and response. Respect `Retry-After`; if a 503 supplies an `alternative_endpoint`, validate and use that declared host. Bound retries and fail without replacing the last known-good bundle.
5. Write to a temporary file, validate the finished JSON and cross-file IDs, then atomically replace the output. Keep the previous published data available for rollback.

Do not poll the API on every app launch. The data is prepared off-device and included in the same repository bundle the app already checks for updates.

## Rating and rank calculation (reference-verified method; adaptation pending data decision)

The user designated [`achedon12/mlbb`](https://github.com/achedon12/mlbb) as a **computation reference**, not as a chosen live data provider. I inspected `src/lib/tier-list.ts` and `tests/unit/tier-list-confidence.test.ts` on `develop` at reference HEAD `66d14898cde5e7d44ebe4ce0d80a955c3e56cfd4` (2026-12-04). The implementation explicitly says win rate measures results after play, ban rate captures draft denial, and pick rate is excluded from power score but used to judge measurement reliability and order heroes within a tier.

### Reference algorithm

The reference operates on rates expressed in **percentage points** (e.g. `50.6`, not `0.506`):

```text
rawScore     = winRate + 0.25 * banRate
thresholds   = S+ >= 56; S >= 53; A >= 50.5; B >= 48; C otherwise
adjustedWR   = 50 + (winRate - 50) * pickRate / (pickRate + 0.3)
score        = round(rawScore, 2)
adjustedScore = round(adjustedWR + 0.25 * banRate, 2)
fragile      = pickRate < 0.3 OR abs(winRate - adjustedWR) >= 2
```

The unrounded raw score determines the tier. The reference rounds both exported scores to two decimal places and orders within each tier by reliable measurements first, rounded `adjustedScore` descending, then rounded `score` descending; add stable hero ID ascending only as a deterministic final tie-break. `pickRate` is not part of the raw score. The reference promotes a tier leader from the first reliable measurement, falling back to the first entry only when all are flagged fragile. The code's rank list is `S+`, `S`, `A`, `B`, `C`.

The `0.3` and `2` constants are heuristics documented in that source, not match-count-based confidence intervals. Its tests verify the adjustment at threshold, for common and no-pick cases; fragility below the pick threshold and for an extreme high win rate; and the reliable-first ordering / raw-score tier rule. The reference has no count-based sample-size guarantee in this algorithm.

### Adaptation to this app and selected source

Implement equivalent behavior as a versioned local calculator. The provider choice is now Rone; confirm its live response and hosted-use fit before publishing imported data. Convert fractional API fields to percentage points exactly once for calculation (`0.506 -> 50.6`) and preserve normalized fractions in source data if that matches the asset contract. Keep full precision through tier and fragility calculations; reproduce the reference's two-decimal score rounding for within-tier order, then use stable hero ID as a final deterministic tie-break. Do not conflate source API ordering with this composite ordering, and keep scope at **all ranks, past 7 days**.

This method is now the implementation target in place of the former provisional 50/30/20 bounded score. Do not silently clamp or replace the reference thresholds. Before release, test source units and the adaptation with fixtures, plus boundaries at each tier and fragility threshold. The reference's GitHub `LICENSE` identifies its source code as MIT, but explicitly excludes game datasets and visual assets; treat that repository as a method reference, not a license for reusing its data. If implementation copies substantial code, preserve the MIT notice; do not copy source data absent its own rights basis.

This is a draft-priority/meta index, not an objective probability of winning or a causal estimate of hero strength. Do not imply these are provider-published tiers; they are tiers calculated by this app using the documented reference method.

## Implementation phases

### Phase 0 — map the stable data-update contract (blocker)

- Locate the actual stable-build downloader, repository manifest, supported bundle filenames, schema/version checks, integrity validation, and rollback behavior.
- Compare that contract with this branch. Identify the smallest consumer change needed for the ranking asset.
- If the stable implementation cannot be located in this checkout, do not replace it from assumptions; obtain the exact stable source/build or file contract first.

### Phase 1 — pin and validate source data

- **Implemented:** `scripts/build_hero_rankings.py` contains typed Rone response parsing, injectable transport, documented-host allowlisting, pagination, bounded retries, response limits, and strict fractional-rate/roster validation. Provider parsing is separate from rating math.
- **Tests present:** raw Rone and compact Termux-projection parsing, pagination, bad envelope, units, duplicates, 503 failover, and host/redirect checks. Live responses and actual provider edge cases remain unverified; the sandbox cannot call Rone hosts.
- Before publishing, capture an authorized live response from an allowed runner and confirm the current endpoint schema and complete 133-ID roster coverage. The user confirms non-profit/no-ads use; implement visible Rone attribution in app UI.

### Phase 2 — calculate and build ready-to-use data

- **Implemented:** reference-equivalent score, thresholds, pick-based adjustment, fragility flag, rounded ordering, deterministic ID tie-break, data fingerprint, metadata, JSON validation, and atomic write in the producer.
- **Tests present:** formula/unit conversion, tier boundaries, low-sample cases, ordering, roster mismatch, deterministic metadata, and preservation of a prior file on validation failure.
- Snapshot generation is intentionally blocked until a live, complete Rone slice is available and terms permit distribution. Then compare the full IDs/count with the roster and run both the general and dedicated validators.
- Keep source API responses out of app runtime and do not commit secrets or unnecessary raw source dumps.

### Phase 3 — integrate with existing bundle updater

- Add the ranking asset to the updater's manifest only after Phase 0 confirms its contract.
- Stage downloaded data, verify version/schema/hash and complete roster, then publish atomically; retain a last-known-good snapshot on parse, network, or integrity failures.
- Expose score/rank/tier and source date/scope in the relevant hero screens, with attribution required by the ultimately selected provider and the caveat that rates have no sample counts.
- Preserve old bundle compatibility with optional/default parsing or an explicit schema migration.

### Phase 4 — refresh workflow and release checks

- **Implemented:** `.github/workflows/update-dataset.yml` runs deterministic Python tests on pushes and PRs. A manual `workflow_dispatch` fetches Rone, builds and validates the complete snapshot, commits the generated asset to a supplied existing non-main topic branch, and opens a PR to `main` (or reuses that branch's existing open PR). It does not fetch data on ordinary pushes or PRs and never commits dataset changes directly to `main`.
- GitHub exposes manual dispatch after the workflow is present on the default branch. When launching it, provide an existing topic branch in the required `target_branch` input. The workflow's resulting commit triggers tests, not another dataset fetch.
- A live refresh remains unverified until the Rone response covers the complete roster and passes the producer's checks. Do not infer a game patch from the calendar date.
- Keep network-dependent refreshes separate from deterministic PR tests to avoid flaky builds and unnecessary API calls.

## Acceptance criteria

- A live, authorized Rone response for `rank=all`, `days=7` has been captured and its schema matches the importer contract; the OpenAPI example alone is not treated as live verification.
- Every imported hero maps by ID; missing/duplicate/unmatched IDs fail the update without modifying the last-good bundle.
- Decimal rates remain fractions end-to-end; display conversion is isolated to UI formatting.
- The reference-equivalent score, tier, adjusted ordering, and low-sample flag are reproducible; percentage-point conversion, tier/fragility boundaries, tie, malformed-input, and compatibility tests pass.
- The data package records source, UTC snapshot time, scope, formula/calculator version, and required attribution; unknown patch/sample-count metadata stays unknown.
- The stable app's existing version-check/download path can install the ready bundle, continue offline, and fall back to its previous data on failure.
- Rone's hosted-use terms are satisfied before publishing imported data: visible attribution, non-profit use, and written permission before any advertising/commercial use.

## Skill.md quality gates

- **Current use:** producer and tests are isolated from `GameData`; no consumer schema changes reach the app until the stable producer→bundle→consumer contract is verified.
- **Continuous future use:** pinned scope/version, bounded retries, atomic writes, complete-roster validation, last-known-good rollback, and no per-launch API dependency.
- **Contribution/reuse:** source parsing, score calculation, and bundle output are separate testable functions; validation plugs into the existing asset validator.
- **Future-proof:** schema/calculator versions and source provenance travel with the dataset; patch and unavailable sample-size facts are never guessed.
- **Flexibility/general use:** configurable host, rank, timeframe, and output path; no assumptions that the roster always has 133 heroes, while strict matching protects against drift.
