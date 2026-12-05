# Rone Arena Heroes API — maximization plan

**Date:** 2026-12-05
**Status:** proposal, not implemented. Nothing here changes assets or Kotlin yet.
**Scope:** the ten Heroes endpoints on `https://arena.fastapicloud.dev/api` (mirror `https://arena.rone.dev/api`), version `1.9.7`.
**Review lens:** [`skills/codebase-quality-review/skill.md`](../../skills/codebase-quality-review/skill.md) — every phase below is judged against its five checks (§8), and its contract rule (Python producer → JSON asset → Kotlin consumer must agree exactly) drives the file list in each phase.

Related: [`hero-ranking-source-audit.md`](hero-ranking-source-audit.md) (provider choice and terms), [`hero-ranking-implementation-canvas.md`](hero-ranking-implementation-canvas.md) (the shipped rank producer), [`todo.md`](todo.md) (P0–P3 feature backlog this plan feeds).

---

## 1. Where the API already touches the app

Verified in this checkout, not from memory:

```
GitHub Actions (release.yml, update-dataset job, manual dispatch on main)
  └─ scripts/build_hero_rankings.py --fetch
       └─ GET /api/heroes/rank?days=7&rank=all&sort_field=win_rate&sort_order=desc&size=1000&index=N&lang=en
            (host failover fastapicloud → rone, Retry-After, 503 alternative_endpoint, bounded body)
       └─ achedon12/mlbb score = win + 0.25 × ban, tiers S+ ≥56 / S ≥53 / A ≥50.5 / B ≥48
       └─ merge into assets/heroes/ranking.json → key "rankings" (tier snapshot under "heroes" preserved)
  └─ scripts/validate_assets.py
  └─ commit to main
  └─ sync_cdn job → scripts/sync_cdn_assets.py → heighxomium/repo.cdn @ repo.001/datasets/ (all *.json)
        └─ Android Settings → DatasetUpdater (branch-ref → jsDelivr/raw) → DatasetStore generation → GameData.load
```

- **Only one of the ten endpoints is used today** (`/api/heroes/rank`). It is fetched for a single slice: all ranks, 7 days.
- The generated `rankings` block is **bundled, validated, mirrored and downloaded, but never read by Kotlin**: `Models.kt:315-320` merges only the sidecar's `heroes` array (the MLBBDex tier snapshot), so `rankings.heroes[].score/compositeRank/adjustedScore/lowSample/winRateRank` reach the device and are discarded.
- `Hero.patchTrend` is a `0.0` placeholder in the shipped snapshot (`ranking.json` → `heroes[]`), and no script produces it (`patchTrend` appears only in `_migrate_split.py`).
- `synergies.json` mixes two matchup sources; the 2026-11-21 audit lists 43 heroes on the "MLBBHub direct ranked counters" fallback. Rone's `/counters` and `/stats` publish measured pairing tables for every hero.
- `GameData.topMetaHeroes` (`Models.kt:640`) has no caller since the Home simplification.
- Runtime constraint that must not change: **the Android app never calls Rone directly.** `DatasetUpdater` is the only runtime network client and it talks to the CDN mirror. Offline-first, rate limits (50 req / 10 s) and the hosted-API terms (visible attribution, non-commercial community use) all point the same way.

---

## 2. Endpoint → asset → consumer map

| # | Endpoint | producer output | Kotlin consumer | today |
|---|---|---|---|---|
| 1 | `GET /api/heroes` | roster diff + id/name/slug cross-check (no new asset) | `catalog/heroes.json` validator | unused |
| 2 | `GET /api/heroes/rank` | `heroes/ranking.json` → `rankings.scopes[<days>-<rank>]` | tier list, sort, scope chips | 1 slice only |
| 3 | `GET /api/heroes/positions` | lane/role cross-check of `Hero.lane`/`lanes`/`role` | `validate_assets.py` | unused |
| 4 | `GET /api/heroes/{id}` | enrich `heroes/skills.json` (+CD/cost/tags/skill order), `heroes/lore.json` (+story, relation prose) | Hero Detail skills/lore | unused |
| 5 | `GET /api/heroes/{id}/stats` | ally-side pairing → `heroes/synergies.json` (`goodWith`/`bestPartners` + `winRateDelta`) | matchup cards | unused |
| 6 | `GET /api/heroes/{id}/skill-combos` | **new** `heroes/combos.json` | Hero Detail + overlay cheat sheet | unused |
| 7 | `GET /api/heroes/{id}/trends` | **new** `heroes/trends.json` (7 daily points) + real `patchTrend` | sparkline, rising/falling chips | unused |
| 8 | `GET /api/heroes/{id}/relations` | cross-check only (curated assist/strong/weak ids) | validator assertion | unused |
| 9 | `GET /api/heroes/{id}/counters` | enemy-side pairing → `synergies.json` (`counters`/`counteredBy` + deltas) | matchup cards | unused |
| 10 | `GET /api/heroes/{id}/compatibility` | **do not build on yet** — returns a byte-identical record to `/stats` (same `_id`, `camp_type: "1"`) | — | unused |

Two verified semantics that the producers must encode, not guess:

- `camp_type` selects the pairing side: `"1"` = ally table (`sub_hero` raises the hero's win rate), `"0"` = enemy table. `/counters` is the `camp_type: "0"` twin of the same record.
- Rates are **0–1 fractions**; `increase_win_rate` is an absolute delta in the same units (+0.039315 = +3.93 pp). `Hero.winRate/pickRate/banRate` already store fractions — keep that; never store 0–100.

---

## 3. Non-negotiable design rules

1. **One producer module, many endpoints.** Extract `scripts/rone_client.py` from `build_hero_rankings.py:fetch_rone_pages` before adding a second call site. It already has the hard parts (allowlisted redirects, `MAX_RESPONSE_BYTES`, Retry-After, 503 failover, bounded pages); keep them, add a token bucket (≤5 req/s) and a generic `get_json(path, params)` plus `get_heroes_endpoint(hero_id, name)`.
2. **`{hero_identifier}` is always the numeric roster id.** Slugs work (`/api/heroes/nolan/stats` returned the same record as `/122/stats`) but ids are the join key; per the source audit, never fall back to name matching.
3. **New sidecars are registered in exactly one place:** `DatasetStore.heroSidecarPaths` (`DatasetStore.kt:71`). The manifest, the install validator and `Models.mergedRecords` all read that list, and `validate_assets.py` fails if the globbed sidecars on disk and the manifest disagree. `sync_cdn_assets.py` mirrors every `*.json` under `assets/`, so CDN pickup is automatic; the download goes 71 → 73 files.
4. **Every generated document carries** `schemaVersion`, `version` (patch-bearing), `updated`/`fetchedAt` (ISO-8601 with timezone), `source`, `sourceEndpoint`, `attribution`, `rateUnits`, `scope`, and per-record `id`. Field set is additive-only; a rename or type change bumps `schemaVersion` and keeps the old field for one release.
5. **Project, don't mirror.** Upstream payloads carry Chinese config objects (`caption`, `configId`, `linkId`, `_id`, `sort`, `createdUser`) and wsrv-proxied art URLs. Write only the fields Kotlin reads, sorted, deterministic (`sort_keys`, fixed indent, explicit `ensure_ascii`/encoding), atomic write via the existing `_atomic_write_json`. Portraits stay the bundled `.webp` set — no runtime image fetching.
6. **Missing stays missing.** A hero with no combos or an empty pairing table produces an absent/empty array, never an invented recommendation, and the UI labels it "no recorded data" (same rule as the existing matchup copy).
7. **Failure isolation per endpoint.** One broken endpoint must not block the rank snapshot that already ships: each producer stage writes its own asset and reports its own status; `update-dataset` runs stages independently and fails the job only if a stage that previously succeeded now fails (regression gate), not on a genuinely new endpoint's first outage.
8. **Attribution becomes visible.** `rankings.attribution` exists in JSON but is not shown in the app. Any screen rendering Rone-derived numbers shows a provenance line: provider, scope, window, snapshot date.

---

## 4. Phased plan

### Phase 0 — Foundations (no user-visible change)

| Change | File | Notes |
|---|---|---|
| Extract shared HTTP client (throttle, failover, retries, bounded reads) | `scripts/rone_client.py` (new) | `build_hero_rankings.py` becomes its first caller; behaviour-preserving refactor |
| Recorded-response fixtures + client unit tests (no live network in CI) | `scripts/test_rone_client.py` (new), `scripts/testdata/rone/*.json` | Follows `test_build_hero_rankings.py`'s transport-injection pattern |
| Asset schema helper (envelope, validation, atomic write) | `scripts/rone_assets.py` (new) | One place for rule 4/5 |

Acceptance: `python3 scripts/test_*.py` passes with the network disabled; the existing `ranking.json` output is byte-identical before/after the refactor (compare `generatedAt`-masked dumps).

### Phase 1 — Consume what already ships (highest value per line of code)

- Read `ranking.json.rankings` in Kotlin: add `compositeRank`, `score`, `adjustedScore`, `winRateRank`, `lowSample` to `Hero`; `tier`/`tierSource` prefer the Rone block and fall back to the MLBBDex snapshot so an older downloaded generation still parses (rule 4).
- Heroes list: sort by tier/composite score, show a tier chip and the `lowSample` caveat; delete or wire `GameData.topMetaHeroes` (dead code).
- Extend the rank producer to a small scope matrix — `days ∈ {1,7,30}` × `rank ∈ {all, mythic, glory}` is 9 requests at `size=1000`, well inside the rate budget — stored as `rankings.scopes["7d-all"].heroes[]`, keeping today's single block as `scopes["7d-all"]` for backward compatibility.
- `/api/heroes/positions`: fetch once, emit a lane/role cross-check report; `validate_assets.py` warns when `Hero.lane`/`role` disagrees with `roadsort`/`sortid`. Repair drift in a separate, reviewed data commit — never silently.

Acceptance: tier sort and scope chips work offline from a downloaded generation; a pre-Phase-1 generation still loads (fallback path) and is unit-tested.

### Phase 2 — Per-hero enrichment (the bulk of the new value)

One pass over the roster, 133 heroes × 5 endpoints ≈ 665 requests ≈ 2.5 min at 5 req/s:

| Endpoint | Asset | Fields written |
|---|---|---|
| `/api/heroes/{id}` | `heroes/skills.json` (extend) | `skills[].skillId`, `cdCost`, `tags[]`, `skillOrder` (from `recommendlevel`), `difficulty` (upstream is a 0–100 string; divide by 10 and document it), `specialty[]`, `story` |
| `/api/heroes/{id}` | `heroes/lore.json` (extend) | `story`, `relationReason` (the `relation.assist/strong/weak.desc` prose — today `countersReason` is `""`) |
| `/api/heroes/{id}/stats` | `heroes/synergies.json` (extend) | `goodWith[]`/`bestPartners[]` + `winRateDelta` per id, `matchupDataSource = "Rone Arena API"`, window/scope/updated |
| `/api/heroes/{id}/counters` | `heroes/synergies.json` (extend) | `counters[]`/`counteredBy[]` + `winRateDelta`, same provenance block; retires the 43-hero MLBBHub fallback once coverage is 133/133 |
| `/api/heroes/{id}/skill-combos` | `heroes/combos.json` (new) | `combos[]: {title, description, skillIds[]}` |
| `/api/heroes/{id}/trends` | `heroes/trends.json` (new) | `days[]: {date, winRate, pickRate, banRate}`, plus derived `patchTrend` (last − first win rate, signed fraction) written back into `ranking.json.heroes[]` so the existing field finally means something |
| `/api/heroes/{id}/relations` | — | cross-check only: assert the curated `assist/strong/weak` ids are a subset-compatible with the measured pairing direction; log disagreements, don't overwrite |
| `/api/heroes/{id}/compatibility` | — | fetched only in a test that asserts it still equals `/stats`; excluded from the producer while it is an alias (avoids two assets that can silently diverge) |

Kotlin: register `heroes/combos.json` and `heroes/trends.json` in `DatasetStore.heroSidecarPaths`; extend `Hero` with `combos`, `trendDays`, `patchTrend` (now real), `winRateDelta` maps; replace the sentinel-based `hasLiveStats` with an explicit `hasTrackedData` flag written by the producer (see §8, MAJOR-2), keeping the old heuristic as a one-release fallback.

Acceptance: every screen renders from a downloaded generation with the network off; `validate_assets.py` covers the new sidecars (ids resolve, rates within 0–1, no self-links, no duplicate ids in a list, trend dates strictly increasing, 7-day length); `DatasetStoreTest` covers the two new files in the manifest.

### Phase 3 — Presentation

- **Hero Detail:** measured matchup cards ("+3.9% with Chip", "−16.4% vs Roger") replacing bare id chips; a provenance line; combos section; 7-day trend sparkline; skill list gains CD/cost, tags and recommended order.
- **Heroes list:** scope selector (rank tier + window), tier sort, rising/falling trend chip from `patchTrend`.
- **Overlay cheat sheet:** combos + skill order for the selected hero inside the existing overlay host — this is the P1 "in-game hero cheat sheet" in `todo.md`, and it must join the single floating bubble (P0 constraint there), not add a second one.
- **Settings → dataset card:** per-file version rows already exist; add the Rone attribution string and snapshot date (terms requirement).

### Phase 4 — Roster integrity

- `/api/heroes` (1–2 requests at `size=1000`): diff upstream ids against the catalogue. A new upstream id → validator warning + a tracked follow-up (portrait, guides, sidecars), never an auto-created hero with no art. A catalogue id missing upstream → warning only; do not delete.
- Name/slug cross-check for display only; ids stay authoritative.

---

## 5. Request and size budget

| Stage | Requests | Est. runtime |
|---|---|---|
| Rank scopes (3 days × 3 ranks) | 3–9 | < 10 s |
| `/api/heroes` + `/positions` | 2–4 | < 5 s |
| Per-hero × 5 endpoints × 133 | 665 | ≈ 2.5 min at 5 req/s |
| **Total** | **≈ 680** | **≈ 3 min** in CI, manual dispatch |

Payload discipline keeps the download small: per-hero detail responses are 4–20 KB raw but project to a few hundred bytes each; budget ≤150 KB per new sidecar and ≤0.5 MB added to the whole generation. Every request keeps the existing 4 MB response cap and 15 s timeout.

---

## 6. CI changes

- `update-dataset` (manual, main): `build_hero_rankings.py` → then `build_hero_details.py`, `build_hero_matchups.py`, `build_hero_trends.py` (or one `build_rone_assets.py --stages …`), each `validate_assets.py`-gated, then the existing single commit to main.
- `python-tests`: client, per-stage and projection tests on push/PR, offline.
- `sync_cdn` and `build-release` need no change beyond the larger manifest.
- Keep the existing invariant: nothing reaches `main` or the CDN unless `validate_assets.py` passes.

---

## 7. Explicitly out of scope here

- Direct Rone calls from the Android app (see §1 last bullet). Revisit only if a future review establishes a need, and then behind the same staged-generation path.
- The Academy / Esports / Player / Tools groups. One adjacency worth its own review later: `/api/academy/heroes/{id}/builds?lane=…` could cross-check `heroes/build.json.coreItems`, which is currently a single unversioned list.
- Hero art: upstream `painting`/`head_big` URLs are wsrv-proxied and Moonton-hosted; the bundled `.webp` set stays the only art source.

---

## 8. Skill scorecard for this plan

- **[1. Current use] PASS** — every phase extends the existing chain (`build_hero_rankings.py` → asset → `validate_assets.py` → `DatasetStore` → `Models.kt`) instead of adding a parallel one; Phase 0 is behaviour-preserving; Phase 1 keeps a fallback so an already-downloaded older generation still parses.
- **[2. Continuous future use] PASS with one RISK** — per-stage isolation plus regression gating keeps one flaky endpoint from blocking shipped data; the RISK is the 665-request pass on a 50 req/10 s service, mitigated by the token bucket, bounded retries and the fact that this is a manual-dispatch job, not a per-commit one.
- **[3. Contribution and reusability] PASS** — one client, one asset-envelope helper, and sidecars that serve both Hero Detail and the overlay; it also retires an existing dead asset (`rankings` block) rather than adding more.
- **[4. Future-proof] PASS** — `schemaVersion` on every document, additive-only fields, numeric-id joins, alias avoidance (`/compatibility`), and no dependence on upstream's Chinese config objects or nested `_id`s.
- **[5. Flexibility and general use] PASS** — stages are independently runnable and individually skippable; the scope matrix is data, not code; no abstraction beyond what two call sites already justify.

### Issues the plan must not paper over (existing, verified)

- **MAJOR [Contract/JSON]** `heroes/ranking.json.rankings` is generated, validated, mirrored and downloaded but never read by Kotlin (`Models.kt:315-320` merges only the `heroes` array). Fix: Phase 1 consumes it; until then it is dead weight in every generation.
- **MAJOR [Kotlin]** `Hero.hasLiveStats` (`Models.kt:119-121`) infers "no tracked data" from magic sentinels (0.50 / 0.03 / 0.03). A hero genuinely at 50.00% is mislabelled. Fix: explicit producer-written `hasTrackedData`, heuristic kept one release as fallback.
- **MAJOR [Python/JSON]** `patchTrend` is a static `0.0` placeholder with no producer (`grep`: only `_migrate_split.py`). Fix: Phase 2 derives it from `/trends`.
- **MAJOR [Contract]** Seven overlapping relationship fields (`counters`, `counteredBy`, `goodAgainst`, `badAgainst`, `synergies`, `goodWith`, `bestPartners`) carry two different sources and no deltas. Fix: Phase 2 collapses them to one measured source with provenance, keeping the curated lists only where the measured table is empty.
- **MINOR [Kotlin]** `GameData.topMetaHeroes` (`Models.kt:640`) is dead code after the Home simplification (`docs/main/overview.md` §11).
- **MINOR [Python]** `build_hero_rankings.py:fetch_rone_pages` hardcodes one endpoint and query; a second call site today would be copy-paste. Fix: Phase 0 extraction.

### What is already good (do not churn)

Atomic writes, deterministic output, roster-completeness validation (`parse_rone_pages` requires exactly one row per expected id), bounded response reads, allowlisted redirects, Retry-After/503 failover, transport injection for tests, and the manifest/disk agreement check in `validate_assets.py`. The new stages should reuse all of it.

---

## 9. Decisions needed before implementation

1. **Scope matrix size** — 3×3 (9 requests, one snapshot per cell) or 7-day only plus mythic (2 requests)? More cells mean a richer UI and a bigger asset.
2. **Matchup source of truth** — replace the curated/MLBBHub lists outright with Rone deltas, or keep curated as a labelled secondary row? (Audit guidance: associations are not guarantees; either way both need provenance.)
3. **`difficulty` scale** — upstream `"60"` vs the catalogue's 1–10 ints. Proposed `/10`; needs a spot-check against a few heroes before it ships.
4. **Overlay cheat sheet priority** — Phase 3 puts it behind the P0 unified-bubble work in `todo.md`; confirm it waits, or pull the combos sidecar forward into the existing guide widget.
5. **Cadence** — keep manual dispatch, or schedule the rank scope refresh daily and the per-hero pass weekly?

---

## 10. Implementation record (2026-12-05)

Applied on branch `arena/f67bd1b8-repo-001`. Python is fully tested offline (144 tests); Kotlin changes are written but **not compiled in this environment** (no JDK/Android SDK available), so `./gradlew :app:testDebugUnitTest` in CI is the compile gate for §10.4.

### 10.1 Deviations from the plan above

- **No new sidecars.** The plan proposed `heroes/combos.json` and `heroes/trends.json`. Both were folded into files the manifest already owns — combos into `skills.json`, trends into `ranking.json`'s tier-snapshot rows — so `DatasetStore.heroSidecarPaths`, the CDN mirror and the 71-file download are untouched, and the shipped assets stay valid until the producers have run. This is strictly safer than the original plan and satisfies the same contract.
- **Measured matchup direction, verified rather than assumed.** Cross-checking the live `/counters` payload for hero 122 against the shipped `synergies.json` showed that in the enemy table (`camp_type "0"`) a **positive** `increase_win_rate` lists heroes this hero *beats* (3/5 overlap with the existing `counters` array) and a **negative** delta lists the heroes that beat it (3/5 overlap with `counteredBy`). The earlier working assumption had this inverted; the producer now asserts `camp_type` and both directions, and the validator checks that every listed id carries a delta.
- **`difficulty` and `specialty` are not written.** Upstream publishes `"60"` on a 0–100 scale (÷10 matches the catalogue's `6`), but the catalogue already carries both fields with equal values, so writing them would add churn and override risk for no new information.
- **Unpublished heroes are skipped, not fatal.** An empty record set for one hero no longer aborts a stage for the other 132; malformed payloads still fail closed.

### 10.2 What was implemented

| Area | Files |
|---|---|
| Shared client (hosts, bounded bodies, `Retry-After`, 503 failover, allowlisted redirects, 5 req/s throttle) | `scripts/rone_client.py` |
| Shared sidecar contract (validators, deterministic atomic writes, additive per-id overlays, `updated` bump) | `scripts/rone_assets.py` |
| Rank producer refactored onto both; public API and all 27 existing tests unchanged | `scripts/build_hero_rankings.py` |
| New producer: `detail`, `matchups`, `trends`, `audit` stages, live or `--input-dir` captured source, `--dry-run` | `scripts/build_hero_enrichment.py` |
| Tests: 56 new Python tests, fixtures trimmed from real captured responses | `scripts/test_rone_client.py`, `scripts/test_rone_assets.py`, `scripts/test_build_hero_enrichment.py`, `scripts/test_validate_assets.py` |
| Validator checks the optional keys when present and ignores them when absent | `scripts/validate_assets.py` |
| `update_assets` job runs the enrichment stages with per-stage isolation behind the hard validator gate; new `enrich_heroes` dispatch input | `.github/workflows/release.yml` |
| Kotlin model: consumes the previously discarded `rankings` block, parses the enrichment keys, replaces sentinel-based `hasLiveStats`, deletes dead `topMetaHeroes` | `app/src/main/java/com/mlbb/plus/ui/model/Models.kt` |
| Kotlin UI: combos card on Hero Detail, measured delta on matchup tiles (absent-safe) | `app/src/main/java/com/mlbb/plus/ui/screens/HeroDetailScreen.kt` |
| Kotlin tests for the new model surface | `app/src/test/java/com/mlbb/plus/ui/model/HeroRoneEnrichmentTest.kt` |
| Docs synced | `docs/main/structure.md`, `docs/main/overview.md`, `docs/temp/readme.md` |

### 10.3 Known gaps

1. **The enrichment data is not in the repository yet.** This sandbox cannot reach `arena.fastapicloud.dev` from `bash`, so the producers could not be run against the live API. The shipped `skills.json`, `synergies.json` and `ranking.json` are unchanged; the new keys appear after the first `update_assets` dispatch with `enrich_heroes` on (≈800 requests, ≈3 min). Until then every screen behaves exactly as before, because each new key is optional in both the validator and the Kotlin loader.
2. **Skills, `skillOrder` and `trendDays` are parsed but not rendered.** `hero.skills` had no UI before this change either. The remaining Phase 3 items are a skills/CD card, a trend line on Hero Detail, tier/scope sorting in the Heroes list, and the overlay cheat sheet (which is gated on the P0 unified-bubble work in `todo.md`).
3. **The rank scope matrix (§4 Phase 1) is not implemented.** The producer still publishes the single all-ranks/7-day slice that `validate_asset` pins; adding scopes means versioning that block, which deserves its own review rather than a quiet extension.
4. **`/api/heroes/{id}/relations` is not fetched.** It was planned as a cross-check only; the measured tables already carry provenance, so it stays out until a stage actually consumes it.

### 10.4 Verification run in this environment

```
python3 -m unittest discover -s scripts -p "test_*.py"   -> Ran 144 tests ... OK
python3 scripts/validate_assets.py                        -> All checks passed (0 warning(s))
                                                           hero rankings: 133 ranked, 133 tier-snapshot
                                                           entries checked, 0 with trend series
```

`./gradlew :app:testDebugUnitTest` and `python3 scripts/validate_assets.py` in CI remain the gates for the Kotlin side and for the first enriched generation.
