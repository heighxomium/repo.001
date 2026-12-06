---
title: Whole-Codebase Quality Sweep — Canvas
type: Plan
updated: 2026-12-06
status: Fixed (sweep 2, pass 2)
tags: audit, refactoring, skills, whole-repo
related: [docs/main/pipeline.md, docs/main/structure.md, docs/temp/history.md]
---

# Canvas: whole-codebase quality sweep (2026-12-06)

**Method.** Every directory scanned with the matching `skills/` playbook. `app/keystore/` is
excluded from the scan by instruction; it is tracked into Git history and is handled only as a
*report* item (S-1), never edited here.

| Area | Primary skill(s) |
|---|---|
| Tree layout, naming, folder rules | `repo-directory-tree` |
| Cross-layer contract (Python → JSON → Kotlin) | `codebase-quality-review` |
| `app/src/main/java/**` Kotlin | `android-code-review`, `android-code-review` §7 checklists |
| `app/src/main/res`, `AndroidManifest.xml` | `security-secrets`, `app-quality` |
| `scripts/**` Python | `python-dev` |
| `app/src/main/assets/**`, `test/**` JSON | `json`, `codebase-quality-review` |
| `.github/workflows/**` | `android-ci`, `github-mastery` |
| `docs/**`, `skills/**`, root docs | `docs-management` |
| Shell / CI commands | `shell-bash` |

Severity: **BLOCKER** breaks current use or the producer→asset→consumer contract; **MAJOR**
degrades continuous use, blocks reuse, or hides failures; **MINOR** clarity/waste with a cheap
fix.

---

## 1. Findings (first pass)

### Kotlin — `app/src/main/java/com/mlbb/plus/**`

#### K-1 · MAJOR · Dead legacy palette and aliases
`ui/theme/MLBBPlusTheme.kt`

`object AppUiColors` is a second, complete dark palette (26 colour fields) that **no code
references** (`grep AppUiColors` → only its own declaration). Above it, 16 top-level
"back-compat aliases" (`SurfaceDark`, `SurfaceCard`, `SurfaceMid`, `SurfaceElevated`,
`TextPrimary`, `TextSecondary`, `TextDisabled`, `MLBBGold`, `SuccessGreen`, `ErrorRed`,
`InfoBlue`, `MLBBRed`, `MLBBTeal`, `MLBBBlue`, `TierSPlus`, `TierAPlus`) are each referenced
**zero times**. The live palette is `MLBBPlusColors` + `AppColorTokens`/`AppExtendedColors`
(`ui/theme/Color.kt`).

Two palettes that disagree on the same names (`AppUiColors.Gold = 0xFFFFD45A` vs
`MLBBPlusColors.Gold = 0xFFFFD700`) invite a future contributor to pick the wrong one.

**Fix:** delete `AppUiColors` and the 16 unused aliases. Nothing to migrate.

#### K-2 · MINOR · Dead composables and shells
- `ui/components/UiKit.kt`: `AppHeader`, `SubHeading`, `DetailBackBar` — 0 call sites.
- `ui/components/AppComponents.kt`: `ErrorState`, `LoadingState` — 0 call sites.
- `ui/screens/SettingsScreen.kt:461` `SettingsRow` — 0 call sites.
- `ui/screens/HeroesScreen.kt:650` `HeroesScreenContent` and `ui/screens/ItemsScreen.kt:592`
  `ItemsScreenContent` — 0 call sites (leftover wrappers from an earlier structure).

**Fix:** delete all of the above. `HeroesScreen`/`ItemsScreen`/`SettingsScreen` public entry
points are unaffected.

Registering, not changing: `security/PlayIntegrity.kt`, `MLBBPlusApplication`, and
`WidgetBootReceiver` are reported "unused" only because the Android framework and the manifest
instantiate them reflectively. Correct as-is.

#### K-3 · PASS (recorded, not changed)
No `!!`, no unsafe casts, no `GlobalScope` / `runBlocking` / `Dispatchers.Unconfined`, no
`lateinit`, no mutable public state. Every broad `catch` that exists is deliberate and
documented (cancellation re-thrown first, or a parse boundary that logs via `Log.e`). These are
the areas the quality skill flags most and they are already clean; they must not be churned.

### Python — `scripts/**`

#### P-1 · MAJOR · `scripts/` mixes product code with 13 test modules
`scripts/` holds 23 modules, of which **13 are `test_*.py`**. The CI gate is
`python3 -m unittest discover -s scripts -p 'test_*.py'`, so the location is load-bearing; any
move must update the discovery root, the `from scripts import …` imports, and the docs.
23 files in one flat directory also exceeds the ≤20-files-per-folder rule.

**Fix:** move the 13 test modules to `scripts/tests/` **with** a `tests/__init__.py`, update
every discovery invocation to `-s scripts/tests`, and keep importing the producers as
`scripts.*`. This is a pure move; no test logic changes.

#### P-2 · MAJOR · Lint/quality in CI is absent for Python
`android-ci` requires a code-quality gate, not only unit tests. There is no `ruff`
configuration and no lint step; the docstrings are good but nothing enforces style.

**Fix:** add `ruff.toml`, wire a `ruff check` step into the `python-tests` job, and fix every
finding it reports (type hints on helpers, import order, etc.) rather than suppressing.

#### P-3 · MINOR · Missing type hints on production helpers
`scripts/validate_assets.py` has 13 public helpers without annotations (`asset_rel`, `check`,
`load`, `load_records`, …). `python-dev` requires type hints on public functions.

**Fix:** annotate them. Behaviour unchanged.

#### P-4 · REGISTER · `scripts/_migrate_split.py`
One-shot migration, already guarded (`refuses to run if target sidecars already exist`), and
documented as such in `docs/temp/history.md`. The quality skill says no unused assets; this is a
deliberate provenance record. **No change.** Moving/renaming to `_archive/` would break the docs
that cite its path.

#### P-5 · REGISTER · `print()` in `validate_assets.py` and `hardening_lanes.py`
`python-dev` says projects use `logging`. Here `print` **is** the output contract: the tests
assert on `result.stdout`, humans read the report, and the file header documents "prints each
failure". Converting to `logging` would need a stdout handler and would change the CI report.
**Ruled not-a-defect**; documented in the canvas so a later sweep does not "fix" it.

#### P-6 · REGISTER · `except BaseException` (hardening_lanes.py:298), `except Exception` (sync_cdn_assets.py:202)
Both wrap `mkstemp`/`os.replace` cleanup and re-`raise` immediately. `BaseException` is correct
there because it includes `KeyboardInterrupt`/`SystemExit` and the temp file must still be
unlinked. **Ruled not-a-defect.**

### JSON assets — `app/src/main/assets/**` and `test/**`

#### J-1 · PASS
All 136 JSON files parse; no duplicate keys, no `NaN`/`Infinity`, no absolute paths, no
secrets. Every evolving asset has `version` + `updated`. `validate_assets.py` already enforces
the producer→asset→consumer contract (schema, ids, reverse symmetry, quantities, prices).

#### J-2 · MINOR · Recorded for the next data refresh
`catalog/items.json.notes` says blessings `4106–4112` are "Individual Roam/Jungle blessing
records", but they are now `status: "retired"` tombstones. The sentence is misleading. Fixing
it by hand also rewrites the whole file's formatting; it is generated state and the note text
is not consumed by the app. **Deferred with reason** (bundle-rewrite risk for a cosmetic
string), logged in `docs/temp/history.md` open items.

### Docs — `docs/**`, root, `skills/**`

#### D-1 · MINOR · No repo map in the root readme
`repo-directory-tree` requires a top-2-level map so a newcomer finds any folder in <30 s. The
root `readme.md` links the docs shelf but has no map.

**Fix:** add a "Repo Map" table (folder · what lives there · what does not).

#### D-2 · MINOR · `scripts/` has no folder README
Same skill: every non-trivial folder gets a ≤5-line README (purpose, contains, do-NOT-put,
entry point). `scripts/`, `test/`, and `app/src/main/assets/` have none.

**Fix:** add `scripts/readme.md`; document the test-data convention inside `docs/main/pipeline.md`
(the `test/` tree is already described there), and the assets layout in `docs/main/data.md` §11.

#### D-3 · PASS
All internal doc links resolve (0 broken across 47 Markdown files). `docs/temp/readme.md`
correctly warns that `temp/` is dated by design — a `temp/` name is allowed by the tree skill
**because** it carries that README. Registering so a later sweep does not propose a destructive
rename.

### CI / workflows — `.github/workflows/**`

#### C-1 · MINOR · No Python lint/type gate
See P-2; the fix lands in `release.yml`'s `python-tests` job.

#### C-2 · PASS
All `uses:` are pinned to a major version, least-privilege `permissions` are present per job,
`update-datasets` refuses to run off `main`, `extract.yml` refuses to run on `main` and
documents its destructive behaviour. No floating `@master`, no `pull_request_target`, no
`${{ inputs }}` injection into a shell string.

### Security — manifests, secrets, logging

#### S-1 · REPORT REQUIRED · Tracked keystore material
`app/keystore/` is **tracked in Git** (`default.p12`, `secrets.txt`, `mlbb-test-release.jks`)
while `.gitignore` ignores those exact patterns elsewhere. `docs/main/setup.md` explains that
`default.p12` / `secrets.txt` are unused and the `.jks` is a deliberate *public test* key.

This directory is excluded from the scan by your instruction, so **nothing is changed**. The
finding is escalated because it needs an owner decision, not a code patch:

- A public test keystore is safe **only** while it is never used for a real release. `build.gradle.kts`
  falls back to it when `KEYSTORE_PATH` is unset — correct for CI, but a local `assembleRelease`
  produces a test-signed APK that looks shippable.
- `secrets.txt` and `default.p12` are dead weight in history and only add confusion.

**Recommendation (owner):** delete `default.p12` + `secrets.txt` from the tree (they are
unreferenced), keep the public test `.jks` with a one-line `README` beside it, and rotate
nothing — no real secret is stored there.

#### S-2 · PASS
Manifest: `exported=true` only on the launcher activity; service and receiver `exported=false`;
no `usesCleartextTraffic`; HTTPS-only endpoints; backup disabled with extraction rules. No
sensitive values in `Log.*` (debug-only messages and error messages without payloads). No
hardcoded secrets in source.

#### S-3 · PASS — recorded anti-pattern trap
The quality skill says "no manual JSON parsing; use kotlinx.serialization". This app **does**
parse with `JSONObject` in `Models.kt`/`JsonLoader`. Converting 136 assets and 1,365 lines to
typed models is a multi-week rewrite with a high regression cost, and the current parser is
already defensive (per-record `runCatching`, null-safe helpers, schema validation at install
time via `DatasetStore`). Ruled **out of scope for a quality sweep**; it is an architecture
decision, not a defect. Logged in open items for a dedicated canvas.

---

### Second-pass findings (found while fixing)

#### K-4 · BLOCKER (caught) · Two half-deleted wrappers
Removing `HeroesScreenContent` / `ItemsScreenContent` left a stray `) {` and the old body in
both files — a compile break that a green Python suite would not have caught. Found by a
brace-balance pass over every changed Kotlin file; fixed, then every file re-checked
(balanced, and `R.string` references all resolve).

#### K-5 · MAJOR · 61 hardcoded user-visible strings
The string subsystem was healthy (44 of 45 resources in use) but newer screens had bypassed it:
`SettingsScreen` alone had 20 literals; `HeroDetailScreen` 15; also `DatasetUpdateCard`,
`KnowledgeBaseScreen`, `ItemDetailScreen`, `AcademyComponents`, `SecuritySection`, `PatchNotesScreen`,
`HomeScreen`, `HeroesScreen`, `ItemsScreen`. Both `app-quality` §8 and `android-code-review`
forbid this outright.

**Fix:** 61 new `stringResource`/`pluralStringResource` call sites + 61 resources (one is a
`<plurals>`), plus a plural for "Show N heroes". Zero hardcoded user-visible text remains
outside the data layer. The one legitimate boundary is documented below.

#### K-6 · REGISTER · `DatasetUpdater.kt` keeps two literal log lines
`DatasetUpdater` builds `DatasetLogLine(text = …)` on `Dispatchers.IO`; `stringResource` needs
a composable context, so putting resources here would mean carrying a `Context` and resolving
strings off the UI thread. The line is an operational log entry, not UI copy. Left as-is with a
note — the right fix is a UI-side mapping when the log is rendered, not a context in the
updater.

#### K-7 · MINOR · `action_retry` orphaned
Its only consumer was `ErrorState` (dead). Removed together with `ErrorState`.

#### P-7 · MAJOR · Python lint was unenforced, and the baseline was dirty
Adding `ruff` surfaced 126 findings, of which these were real defects rather than style:
unused locals (`_migrate_split.py` ×2, `test_sentinel_compiles.py` — which also created a
`TemporaryDirectory` it never used), loop variables rebound (`PLW2901` ×3, a genuine
aliasing hazard), a dict comprehension with a static key (`B035`), unnecessary
comprehensions, `%`-formatting that hid a `%` inside a translatable string, and a blind
`except` in `validate_assets.load()` that would have swallowed a `KeyboardInterrupt`.
Two `noqa`s pointed at rules that were not even enabled.

**Fix:** `ruff.toml` (py310, 120 cols — the codebase's own 95th percentile is 98), the whole
suite clean, and a `ruff check scripts` gate in `python-tests` and in the dataset pre-flight.

#### T-1 · MAJOR (completed) · `scripts/` held 23 modules, 12 of them tests
Moved to `scripts/tests/` with `__init__.py`, package-qualified imports, corrected
`parents[2]` path anchors, `chmod +x`, and every consumer updated (3 CI invocations, 6 docs).

#### D-4 · MINOR · Root had 16 entries
`ruff.toml` was necessary (config belongs in root) and `.ruff_cache/` was untracked and
unignored. Added the ignore; root is now 15 real entries, inside the guideline.

### Third and fourth passes (structural)

#### K-8 · MAJOR · `Models.kt` was 1,366 lines doing three jobs
26 data classes + a 680-line tolerant JSON parser + the process-wide store.
`android-code-review` flags a 500+ line file that mixes data, logic and state.

**Split:** `Models.kt` (565) keeps the constants, `RoleTypes` and the data classes;
`JsonLoader.kt` (694) keeps the private `JSONArray`/`JSONObject` helpers and the parser;
`GameData.kt` (131) keeps the store, which is the parser's only consumer.
Same package, so no import churn. Verified mechanically: all 42 top-level declarations
present, none added, per-file brace/paren balance, no private helper crossing a file
boundary, and every type the two new files reference still resolves.

#### K-9 · BLOCKER (caught by CI, not by me) · `LoadingState()` in a non-composable context
The first attempt put the loading branch inside the `NavHost` **builder** lambda, which is
not `@Composable`; `:app:compileDebugKotlin` failed with "`@Composable` invocations can
only happen from the context of a `@Composable` function". Fixed by hoisting the check
into the Scaffold's composable body as an `if/else`. Recorded because it shows the limit of
this environment: no local Kotlin compiler, so CI is the only compiler, and static
brace-balance checks cannot catch a composable-context error.

#### K-10 · REGISTER · Remaining large files, deliberately not split
`HeroDetailScreen` (928), `ItemDetailScreen` (847), `HeroesScreen` (776),
`OverlayWidgets` (668), `SettingsScreen` (663), `HomeScreen` (650), `JsonLoader` (694).
Each is one cohesive screen or widget file with a single public entry point; the long
functions are declarative Compose trees, not branching logic. Splitting them means moving
nested composables across files and re-threading parameters — a large diff whose only
verification would be a CI round-trip per attempt. Deferred with reason: the access-risk
outweighs the readability gain, and the review skill's actual threshold (500+ lines **and**
mixed responsibilities) no longer applies to `Models.kt`.

#### Verification

| Gate | Result |
|---|---|
| `ci` (Kotlin compile, unit tests, lint, debug APK) | pass |
| `python-tests` (ruff, 270 tests, asset validator) | pass |
| `ruff check scripts` | clean (was 126 findings) |
| `python3 scripts/validate_assets.py` | pass, 2 pre-existing warnings |
| Release/CDN/dataset jobs | skipped, as expected on a PR |

---

# Sweep 2 (same exclusions)

A second full pass, starting from the areas sweep 1 touched least: Gradle build config,
`res/`, `cpp/`, the Kotlin test suite, and the newest model files.

### Real defects found and fixed

#### S2-1 · MAJOR · Tier `C` was unmodelled in three places at once
`heroes/ranking.json` publishes five tiers — `S+ 17, S 16, A 34, B 44, C 22` — and
`HeroesScreen` offers `C` as a filter chip, but:
- `normalizedHeroTier` had no `C` branch, so `C` fell through to the arbitrary-string `else`;
- `tierRank` therefore ranked `C` equal to garbage (`4`, shared with `""`), so the "by tier"
  sort interleaved C with unlabelled rows instead of ordering it after B;
- `AppExtendedColors` had `tierS/tierA/tierB` and no `tierC`, so `tierSemanticColor(C)` returned
  the generic "unknown tier" colour — 22 of 133 heroes rendered with a no-information badge.

**Fix:** `C` is now an explicit tier in all three (`tierC` token added to both palettes;
`normalizedHeroTier` and `tierRank` model it; unknown labels now sort after `C` instead of
colliding with it). No test asserted the old ranks.

Not-a-bug, verified: `groupBy { normalizedHeroTier }` still yields a unique `tier:<T>` key per
section, so the `C` fix cannot reintroduce the duplicate-key crash that started this series.

#### S2-2 · MINOR · `res/values/dimens.xml` was an empty `<resources>` element
The file's own comment claimed it "mirrors AppDimens", but it contained zero `<dimen>`
entries, and the app has no XML layouts to consume them. Deleted; `Dimens.kt` is the source
of truth and its 24 tokens are unchanged.

#### S2-3 · MAJOR · The lint gate was switched off and pointed at a deleted file
`lint { abortOnError = false; checkReleaseBuilds = false }` with a comment "flip
abortOnError once the baseline is clean (see `docs/temp/review-2026-11-27.md`)" — that file
does not exist, so the instruction was unfollowable. Worse, `checkReleaseBuilds = false`
skipped lint for the **release** variant, which is exactly where R8 shrinking can break
reflective access.

**Fix:** release lint re-enabled, `checkDependencies` and all three report formats turned
on explicitly, and the stale reference replaced with what is actually true. `abortOnError`
stays `false` deliberately: making it fail without ever having seen the finding list would
be guesswork, and there is no JVM or Android SDK in this environment to read the list.
**Follow-up needed:** read `app/build/reports/lint-results-debug.xml` from a CI run and then
flip `abortOnError` — that is the one-line change that turns lint into a real gate.

#### S2-4 · MAJOR · The tier vocabulary was unvalidated on the Python side
`build_hero_rankings.TIER_ORDER` is the canonical vocabulary `("S+", "S", "A", "B", "C")`
and `TIER_THRESHOLDS` grades the top four, with **`C` as the implicit fallback** (a score
below 48.0 is simply `"C"`). `validate_assets.py` checked that ranking rows referenced known
hero IDs, but never that `tier` was one of those five strings. A producer bug or hand edit
writing `"B+"` or `"s"` would validate cleanly, ship, and render as a phantom tier section in
`HeroesScreen` — which groups by the raw label.

**Fix:** `RANKING_TIERS` is now declared in the validator and every snapshot row's tier is
checked against it. Verified by injecting `"B+"` (rejected, asset restored byte-identical).

**Why it will not rot:** three tests pin the behaviour — a positive case, a `"B+"` rejection,
a lowercase `"s"` rejection — plus two tests that **mechanically bind the two hand-written
copies** of the vocabulary (`ast`-parsed, so the validator is never imported and the
producer is never executed) and assert `TIER_THRESHOLDS` is exactly `TIER_ORDER[:-1]`.
Confirmed the binding test fails on drift rather than passing vacuously.

#### S2-5 · MINOR · `docs/main` described the file layout from before the sweep-1 split
`structure.md` said `Models.kt (data classes, GameData, JsonLoader)` and `data.md` attributed
the reader to `Models.kt`. Both now name `JsonLoader.kt` and `GameData.kt` separately, and
the two model files sweep 1 added (`ItemBuildTree.kt`, `ItemUsageSummary.kt`) are listed.

### Investigated and cleared (recorded so a later sweep does not redo it)

- **`SENTINEL_HAS_PIN` double definition** (`app/build.gradle.kts` passes `-D…=0|1`; `CMakeLists.txt`
  also emits `SENTINEL_HAS_PIN=${SENTINEL_HAS_PIN}`). This *looks* like it must produce an empty
  `-DSENTINEL_HAS_PIN=` and break `#if`. It does not: AGP `cmake { arguments }` are CMake
  **cache variables**, so `${SENTINEL_HAS_PIN}` substitutes to `0`/`1` and the CMake line is
  merely redundant. Verified by compiling `sentinel.cpp` with g++ on all three paths
  (pinned / unpinned / host-test): clean under `-Wall -Wextra`, and the existing 9-test
  sentinel suite passes.
- **`<queries>` completeness:** all 11 vendor packages the code probes for `resolveActivity`
  are declared; set-equal to the manifest.
- **Lazy-list keys:** every `items()` that could carry duplicates passes a namespaced key
  (`tier:`/`hero:`/`category:`/`item:`), and each namespace is disjoint.
- **`androidx` / Compose / serialization dependencies:** all in use (`kotlinx-serialization`
  drives `DatasetStore`'s revision response and the `@Serializable` nav routes), so nothing
  is dead weight.
- **Tier `C` is not a bug in the producer:** it is the documented fallback below the 48.0
  `B` threshold, not an unhandled case. The defect was only that the *consumers* (Kotlin
  rank, sort, colour) and the *validator* did not model it.
- **Backup rules, ProGuard, CMake flags:** correct and documented; `ic_launcher_background`
  and the mipmaps are referenced, not empty.

## 2. Fix order

1. K-1, K-2 deletions (Kotlin dead code — mechanical, compiler-checked in CI).
2. P-3 annotations, then P-2 `ruff` config + lint step + remaining findings.
3. P-1 test move + discovery-path updates in `release.yml`, docs, and any tooling.
4. D-1, D-2 documentation (repo map, `scripts/readme.md`, pipeline/data notes).
5. Re-scan every area; repeat until a full pass yields no new issue.

## 3. Verification

| Gate | Command |
|---|---|
| Python suite (relocated tests) | `python3 -m unittest discover -s scripts/tests -p 'test_*.py'` |
| Asset contract | `python3 scripts/validate_assets.py` |
| Python lint | `ruff check scripts` |
| Kotlin compile, unit/Robolectric tests, lint, debug APK | CI `ci` job (`:app:testDebugUnitTest :app:lintDebug :app:assembleDebug`) |

## 4. Out of scope (needs its own canvas)

- kotlinx.serialization migration of the asset model layer (S-3).
- Canonical item-ID unification (already queued as R-C in `docs/temp/item-tree-skill-icons-usage-canvas.md`).
- Keystore cleanup (S-1) — owner decision.
- `catalog/items.json` note rewrite (J-2) — rides the next generated data refresh.
