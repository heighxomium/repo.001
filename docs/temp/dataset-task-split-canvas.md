# Canvas: separate update tasks for image datasets and text datasets (2026-12-06)

*Skill pick (per [`skills/readme.md`](../../skills/readme.md), scanned at task time): primary
`brainstorming-planning` (canvas mode), secondary `codebase-quality-review` (contract lens) and
`api-networking` (pipeline lens). Evidence base: `app/src/main/assets/**` (measured below),
`scripts/sync_cdn_assets.py` + `validate_assets.py` + the three producers, `release.yml`'s
update tasks, `DatasetStore.kt`, and `docs/temp/hero-ranking-source-audit.md`. Nothing here is
implemented; every number is reproducible from the workspace.*

**Idea (owner's words):** "is it possible to have separate tasks for datasets (images) and
datasets (texts/description) when updating from the API?"

**One-sentence read:** give the update surface two independent, separately-runnable tasks — a
*text/description* dataset task and an *image* dataset task — instead of one undifferentiated
"dataset update", because the two families differ in cadence, failure domain, review cost and
licence posture. **Spoiler: yes, and the split is cheap — but the image half needs one decision
first (its source/licensing), which is why this is a canvas and not a patch.**

---

## 1. Clarify — what we know

### The two dataset families today

| | Text / description datasets | Image datasets |
|---|---|---|
| What | `catalog/*.json`, `heroes/*.json`, `items/*.json`, `patches/`, `guides/` (57 files), `academy/*.json` — ≈2 MB JSON | `heroes/portraits/*.webp` (133, 1.7 MB), `items/portraits/*.webp` (99, 760 K), `assets/lanes/*.webp` (5, 88 K) — ≈2.5 MB binary |
| Produced by | `build_hero_rankings.py`, `build_hero_enrichment.py`, `build_academy_assets.py`, all gated by `validate_assets.py` | **nothing** — no script fetches, resizes or encodes images; the set was curated once (portrait audit 2026-11-27: every path resolves) |
| Updated from the API? | yes — `release.yml` manual dispatch (`update_assets` → `enrich_heroes` → `update_academy`) | no — the API's image URLs (`head`, `smallmap`, `equipicon` via `wsrv.nl`) are deliberately read past ("bundled assets carry no art URLs") |
| Refresh cadence | every patch (2.2.23 → …) | hero releases, remodels, item art changes — months apart |
| Failure domain | small JSON, deterministic, atomic writes, one validator | large binary transfers, third-party image hosts, encoder non-determinism |
| CDN mirror | `sync_cdn_assets.py` mirrors `*.json` → `repo.001/datasets` | explicitly excluded ("Only `*.json` … binary [not copied]") |
| App-side update | `DatasetStore` generations + `DatasetUpdater` (JSON) | APK-embedded only; no runtime media updates |
| Licence | data: fan-use (the repository `LICENSE` excludes game datasets) | **visual assets are explicitly excluded from the repo LICENSE (Moonton IP)** — see the source audit |

### Why the split is worth asking about (motivations — which of these is yours is a [DECIDE])

1. **Partial runs:** text moves every patch, images move per hero/remodel — one task should not
   re-run (or re-commit, or re-review) the other. Today images cannot be "updated" at all.
2. **Review cost:** binary diffs are unreviewable; keeping media commits out of text PRs keeps
   data changes reviewable line-by-line (the schema-v2 work in this branch is the proof case).
3. **Failure isolation:** a flaky image host must never block or invalidate a text refresh (and
   vice versa) — the workflow already treats its text stages this way (`continue-on-error`
   per stage, per-file "left untouched" semantics).
4. **Bandwidth:** operators on constrained links (Termux was an earlier design target) and CI
   minutes: 2.5 MB of media is ~55% of the bundle; skipping it should be possible.
5. **CDN economics:** the public mirror ships JSON only; a media lane would be its own volume.

### What is already true and needs no change

- Text producers never touch media and vice versa (there is no vice versa yet) — the families
  are already disjoint on disk and in every script's write set.
- `validate_assets.py` already resolves every portrait path and edge-checks the lane webp files.
- `sync_cdn_assets.py`'s JSON-only scope is a deliberate, documented decision — the split
  respects it rather than reversing it.
- Portrait naming is stable and loader-friendly: heroes by slug (`aamon.webp`), items by
  catalogue id (`1001.webp`); `AssetImage` reads them by path, so any new tooling must keep
  those paths.

---

## 2. Diverge — shapes for the split

**A. Two producer entry points, one workflow, two checkboxes.**
New `scripts/build_image_assets.py --fetch` (fetch → verify → resize/encode → manifest),
existing text producers untouched; `release.yml` gains `update_images` next to the existing
six inputs; the commit step splits into a text commit and a media commit.
*For: matches the existing dispatch UX exactly. Against: one big workflow file grows again.*

**B. Two workflows** — `dataset-update.yml` (the current pipeline, minus nothing) and
`media-update.yml` (image fetch/encode/commit), each dispatchable alone.
*For: cleanest failure isolation and permissions separation. Against: duplicated dispatch
plumbing; the "one manual refresh" convenience disappears unless both are dispatched.*

**C. Media as a first-class dataset family (manifest + versioning).**
`heroes/portraits/manifest.json` + `items/portraits/manifest.json` (+ lanes): per file — source
URL, fetched-at, content hash, dimensions, encoder version. `validate_assets.py` verifies
paths against the manifest and hash-stability. This is what makes an image task *a dataset
task* rather than a wget loop — the same `version`/`updated` discipline the JSON datasets have.
*For: skip-unchanged runs come free (content hash), provenance is reviewable text again.
Against: one more schema to keep honest.*

**D. Runtime remote images** (in-app lazy fetch, cache-on-disk).
*Out of scope for this canvas — it is the net-new feature deferred twice already ("remote
icons"). Listed so nobody mistakes this split for it: the split is about **producer tasks**.*

**E. CDN media lane** — `repo.001/media/` mirrored by a `sync_media` task, separate volume,
separate run.
*For: completes the picture (updated images actually reach users without an APK). Against:
binary bandwidth on the public CDN; needs its own decision — easy to add in phase 2.*

**F. Keep images manual, but split the *tasks* anyway** — a `refresh-media-manifest` tool that
records provenance/hashes of the curated files, no fetching.
*For: zero licensing exposure (nothing new is pulled), still gives the manifest/validation
wins. Against: doesn't actually answer "updating from the API" for images.*

---

## 3. Converge — recommendation

**Yes — split, in the shape A + C now, E later, D never (in this canvas).** Concretely:

1. **Text task: unchanged.** `update_assets` / `enrich_heroes` / `update_academy` keep their
   exact semantics and commit set. The split costs them nothing.
2. **Image task: new and separate from day one** — `scripts/build_image_assets.py` with its own
   `--fetch` source selection, its own manifest (C), its own dry-run, and its own commit in the
   workflow (A: one `update_images` checkbox; B stays available if you prefer two workflows).
3. **Policy that makes it a real dataset:** content-hash skip (never re-encode a byte-identical
   image — encoder drift is the classic "2.5 MB diff for nothing" trap), fixed 224-px webp
   policy kept as-is (measured fine in the efficiency canvas), paths frozen (loader contract).
4. **Validation:** `validate_assets.py` gains a manifest section — every manifest entry resolves,
   every portrait on disk is in the manifest (no orphans), hashes match, dimensions within
   policy. Failures name the file, like every other check.
5. **Commit/review separation:** the workflow commits `assets/**/portraits` and the manifests as
   one media commit ("Update image datasets"), separate from "Update Rone hero datasets" —
   so a text PR never contains unreviewable binary noise.

**The one open decision this cannot be planned past:** the image **source and licence posture**.
→ **RESOLVED (2026-12-06, owner decision):** source = the API's own proxied image URLs
(`wsrv.nl/?url=akmweb.youngjoygame.com/…`, Moonton's CDN); posture = the existing non-commercial
fan use with the LICENSE's visual-asset carve-out maintained and a Moonton attribution added;
collab skin art (third-party IP layered on Moonton's, e.g. crossover skins) is excluded.
Everything below §6 is now mechanical.

---

## 4. Plan skeleton (build only on approval)

1. **Goal:** two independently runnable update tasks — text and image — with the image half
   carrying the same dataset discipline (manifest, validation, dry-run, atomic write) as the
   text half. Text behavior: byte-identical outputs.
2. **Changes:** `scripts/build_image_assets.py` (fetch/encode/manifest; injectable transport,
   throttled like `rone_client`), `media-manifest.json` ×2 (+ lanes), `validate_assets.py`
   media section, `release.yml` `update_images` checkbox + split commit, `test_build_image_assets.py`
   with fake transports and a tiny fixture image.
3. **Tests:** manifest determinism (same input → same hash), skip-unchanged, encode policy
   (dimensions/format), validator manifest checks, fetch-discipline (no `/relations`-style
   regressions; image hosts allow-listed).
4. **Regen + validate:** a dry-run against `test/` captures' image URLs (no writes), then one
   real run behind the source decision; `validate_assets.py` and the Python suite green.
5. **Out of scope:** runtime remote images (D), CDN media lane (E — phase 2), any UI change,
   any change to text producers.

---

## 5. Decisions

- [RESOLVED: image source + licence — API-proxied URLs (Moonton CDN), non-commercial fan
  posture kept, LICENSE carve-out + attribution, collab art excluded. Owner decision
  2026-12-06; see §6.]
- [DECIDE: motivation ranking — which of §1's five motivations is primary for you: partial
  runs, review cleanliness, failure isolation, bandwidth, or CDN delivery? It decides whether
  A or B leads, and whether E is phase 2 or never.]
- [DECIDE: task granularity — one workflow with `update_images` (A, recommended) or a separate
  `media-update.yml` (B)?]
- [DECIDE: manifest location/schema — one `media-manifest.json` per family (recommended) vs a
  single top-level media manifest?]
- [DECIDE: encoder policy — content-hash skip (recommended) vs always-re-encode (never
  recommended: non-deterministic binaries) vs fetch-only-no-encode?]
- [DECIDE: are images ever shipped through `DatasetUpdater` (CDN-delivered media generations),
  or APK-only forever? (Affects only phase 2/E, but the manifest design should not preclude it.)]

**Phase 5 (confirm):** does this match the idea you had — text and image updates as
independent, separately runnable tasks, with the image half built as a proper dataset? And
which way do you want the source/licence decision to go, since that is the only thing blocking
a concrete plan?

---

## 6. Resolution + `test/` visual inventory + concrete implementation plan (2026-12-06)

*Follows the owner's go-ahead ("analyze the /test directory … see how we can implement the
visual updates … using the assets from API") and the source/licence resolution above. This
section supersedes §4 where they differ.*

### 6.1 Complete visual inventory of the capture set (62 files, `test/api/**`)

Every `http(s)` value in the captures, bucketed by field (counts = occurrences / unique URLs;
every real image resolves to `akmweb.youngjoygame.com`, Moonton's CDN, reached through the
`wsrv.nl/?url=…` proxy):

| Field | Occ / uniq | What it is | Identity key | Target in app assets |
|---|---|---|---|---|
| `head` | 1168 / 266 | hero square portrait (2 variants per hero) | hero `file` (slug) | `heroes/portraits/{file}.webp` — **exists (133); refresh option** |
| `head_big` | 138 / 133 | hero portrait, large | hero `file` | phase 2 (HQ portraits) |
| `smallmap` | 271 / 133 | hero splash/minimap art | hero `file` | phase 2: `heroes/splashes/{file}.webp` |
| `painting` | 21 / 18 | hero full art / skin paintings | (skin id) | phase 2, **collab skins excluded** |
| `equipicon` | 333 / 178 | equipment icons (full catalogue) | `equipid` | `items/portraits/{equipid}.webp` — **exists (99) → extend to 178 + refresh** |
| `skillicon` | 135 / 67 | skill icons (hero skills + spells + talents) | `skillid` / `battleskillid` / `giftid` | `icons/skills/{skillid}.webp`, `icons/spells/{battleskillid}.webp`, `icons/talents/{giftid}.webp` — **new** |
| `emblem_icon` | 7 / 7 | emblem set icons (`emblem_id` 20001–20012: All/Tank/Assassin/Mage/Fighter/Support/Marksman) | `emblem_id` | `icons/emblems/{emblem_id}.webp` — **new** |
| `sort_icon` | 175 / 6 | hero class icons (6 classes) | class id | `icons/classes/{class}.webp` — **new** |
| `road_sort_icon`, `roadsorticon1/2` | 347 / 7 | lane icons (5 lanes + variants) | lane id | `icons/lanes/{lane}.webp`; could refresh `assets/lanes/` (letter-fallback set) |
| `attriicon` | 28 / 7 | attribute/stat icons (7) | attr id | `icons/attrs/{attr}.webp` — **new** |
| `sorticon1/2`, `squarehead*` | 8 | alternate-class + square portrait variants | — | skip (duplicates) |
| `url` (play.mobilelegends.com) | 2 | share links, not images | — | skip |
| `skillvideo` | — | skill demo videos (mostly empty) | — | out of scope (bundle size) |

Structural facts the pipeline keys on: skill rows carry `skillid` + `skillicon` + `skillname`
(`heroskilllist[].skilllist[]`); spells carry `battleskillid` + `skillicon`; emblem talent rows
carry `giftid` + `skillicon`; `roles.json` carries `emblem_id` + `emblem_icon`; equipment
carries `equipid` + `equipicon`. **Full-catalogue projection** (10-hero sample extrapolated to
133 heroes + full equipment/spell/talent sets): phase 1 ≈ 1,050–1,400 unique icons (≈600–900
skills, 178 equipment, ~12 spells, ~60 talents, 7 emblems, 6 classes, 5 lanes, 7 attrs);
phase 2 adds ~285 hero-art images. At 48–96-px webp (2–6 KB each) phase 1 ≈ **3–6 MB** — the
same size class as today's 2.5 MB portrait set; phase 2 splashes are the heavy ones (~13–30 KB
each).

### 6.2 Implementation plan (concrete)

**A. Data contract (text producers own the paths — no art URLs in datasets, rule preserved).**
Optional icon-path fields, written at merge time from the ids above, all default-null with the
same letter/missing fallback portraits use:
`HeroSkill.icon` → `icons/skills/{skillid}.webp`; `AcademySpell.icon` →
`icons/spells/{battleskillid}.webp`; `AcademyTalent.icon` → `icons/talents/{giftid}.webp`;
`EmblemInfo.icon` → `icons/emblems/{emblem_id}.webp`; equipment reuses the existing
`items/portraits/{equipid}.webp` lookup. Models.kt (`HeroSkill` :40, `EmblemInfo` :66,
`BuildItem` :196, `AcademySpell` :205, `AcademyTalent` :213) parse the fields in the tolerant
base pass (`if (has("icon"))`), so pre-icon generations keep loading — the schema-v2 legacy
overlay discipline. `build_hero_enrichment.py` / `build_academy_assets.py` fill the paths where
their detail payloads carry the ids.

**B. Producer — `scripts/build_image_assets.py` (new).** Consumes an API capture dir
(`--input-dir test/api` replay, same discipline as the text producers); extracts the URL
manifest from the fields above (unproxying `wsrv.nl` for provenance records); fetches through
the injectable transport with `rone_client`-style throttle/retries; **policy = passthrough**
(bytes stored as-is when already webp/png within max-dimension policy — hash-stable by
construction; optional Pillow extra for downscale only when needed); **content-hash skip**
(never rewrite a byte-identical file); atomic writes; per-family `manifest.json` records
`path, sourceUrl, fetchedAt, sha256, bytes, width, height`. One stage per family
(`--stage skills|spells|talents|emblems|classes|lanes|attrs|items|all`) with per-file
left-untouched semantics. Naming keys exactly as §6.1's table.

**C. Validation + tests.** `validate_assets.py` gains a media section: every manifest entry
resolves on disk, every icon on disk is in its manifest (orphans fail), sha256 matches,
dimensions within policy, and every dataset icon path (`HeroSkill.icon` …) resolves — the same
cross-reference rigor as portraits. `scripts/test_build_image_assets.py`: fake transport +
tiny webp fixture bytes (no network, no Pillow), hash-skip determinism, manifest stability,
orphan detection, per-stage isolation. Suite grows past 235.

**D. Workflow — the split tasks (this canvas's whole point).** `release.yml` gains an
independent `update_images` checkbox running the producer after the text tasks, committing
**separately** ("Update image datasets (icons)") so text PRs stay line-reviewable; text tasks
stay byte-identical. `sync_cdn_assets.py` stays JSON-only (media lane = phase 3).

**E. App wiring.** `AssetImage` already loads any `assets/` path — reuse unchanged.
`HeroDetailScreen` skill rows render `HeroSkill.icon` beside the skill name; `AcademyComponents`
renders spell/talent/emblem icons in their rows/cards; `ItemsScreen`/`ItemDetailScreen`
automatically gain the 79 missing equipment icons via the existing id lookup; `GuideModel`/
`Guides.kt` spell chips resolve via name → academy `battleskillid` (phase 2 nicety). Lane and
class icons optionally replace the mini-tracker letter fallback and adorn role filters.

**F. Environment caveat (honesty).** This sandbox's network allowlist does not include
`akmweb.youngjoygame.com`/`wsrv.nl`, so the first real image pull cannot run here — the
producer ships with fake-transport tests, and the first live fetch runs where the network is
open (the `update_images` CI task or the owner's machine). This matches how the text pipeline
is developed (captures replayed locally, live runs in CI).

**Phasing:** phase 1 = A–D + E's detail/academy/items wiring (icons — the ask); phase 2 =
hero art (`smallmap`/`head_big`/`painting`, collab excluded) + guide-spell chips; phase 3 =
CDN media lane + `DatasetUpdater` media generations. Ready to build phase 1 on the word.

*Implementation notes (2026-12-06, post-build — recommended refactoring applied to this
very plan): (a) §6.2A's `icon` path fields were **replaced by derived paths** — every model
already carries its id (`HeroSkill.skillId`, `AcademySpell/AcademyTalent/AcademyRole.id`,
equipment `id`), so one convention (`icons/<family>/<id>.webp`, Kotlin `mediaIconPath`)
replaces four additive schema fields; zero dataset-schema churn, legacy generations load
unchanged. (b) The class/lane/attr families are **deferred**: upstream serves them as
hashed-name SVGs (`de611167….svg`) — no stable identity keys and SVG needs rasterizing
before the platform decoders can use them. Phase 1 therefore covers skills, spells,
talents, emblems and items.*

---

## 7. Release workflow redesign — four tasks + date-based versioning (owner spec, 2026-12-06)

*Still canvas — this section designs `release.yml`; nothing is implemented yet. Owner spec:
four dispatch tasks with these defaults, plus versioning per the owner's literal snippet (§7.3,
updated 2026-12-06).*

### 7.1 The four tasks (replacing today's six inputs)

| # | Task (input) | Default | Runs | Folds in (today) |
|---|---|---|---|---|
| 1 | `update_datasets` — "Python test and update datasets (both image and text)" | **unchecked** | Python suite + `validate_assets` gate → text updates (rankings + enrichment + academy stages) → **image update** (§6 producer) → commits to main | `update_assets`, `enrich_heroes`, `update_academy` (step gates folded away; per-stage left-untouched + audit semantics **kept**), and the suite half of `python-tests` |
| 2 | `ci_and_sync_cdn` — "CI and sync CDN" | **unchecked** | the `ci` job (per-OS Python checks, npm synthetic, gradle `testDebugUnitTest`/`lintDebug`/`assembleDebug`, emulator tests) → `sync_cdn` mirror (JSON; media lane stays phase 3) | `run_ci`, `sync_cdn` |
| 3 | `build_release` — "Build release" | **checked** | asset validation → signing (upload key or test key) → `assembleRelease` + `bundleRelease` → hardening gate → upload `release-apk-and-aab` artifact | `run_release` (the `build-release` job, unchanged otherwise) |
| 4 | `upload_release` — "Upload to GitHub release page" | **unchecked** | **new `publish-release` job**: create the GitHub Release (tag + title = the computed version, generated notes) attaching the APK, AAB and hardening report | *(nothing today — this job does not exist yet)* |

So: `workflow_dispatch` inputs become exactly `update_datasets` (bool, false),
`ci_and_sync_cdn` (bool, false), `build_release` (bool, **true**), `upload_release` (bool,
false). A bare dispatch = "just build and version the release from committed state" — the
common case becomes the default.

### 7.2 Event behavior and job graph (preserved semantics)

- **push / pull_request: unchanged** — `python-tests` + `ci` run as today (PRs always get CI;
  no release secrets ever touch PR code). The four tasks are dispatch-only, matching the
  current "release build is manual-only" security posture.
- **Gate chain (dispatch):** task 3 requires every selected earlier task to be
  *success-or-skipped* (same `always()` pattern as today); task 4 `needs: build_release` +
  its input + the artifact. `build_release` alone with everything else unchecked works —
  that is the new default.
- **Checkout rule kept:** CI/build check out the post-update `main` tip when task 1 ran in the
  same run, else `github.sha`.
- **Commits inside task 1:** text datasets and media in **separate commits** (§3/§6) —
  "Update Rone datasets" and "Update image datasets" — keeping text diffs line-reviewable.
- **CDN mirror:** the push-to-main auto-sync path (datasets/sync tooling changes) is kept, so
  task 1's commits reach `repo.cdn` automatically after their push; task 2's sync covers the
  explicit manual case. Note the consequence as designed: checking task 1 alone still mirrors
  (via the push path), task 2 alone re-mirrors current main.

### 7.3 Versioning (owner's literal spec, updated 2026-12-06)

```yaml
VERSION="v.$(date +'%Y.%m%d').${{ github.run_number }}.${{ github.run_id }}"
```

- **Format (as written):** `v.{YYYY}.{MMDD}.{run_number}.{run_id}` — worked example for
  today's run #83 (run id `1762428582909`): **`v.2026.1206.83.1762428582909`**. Segment
  semantics:
  - `v.` — literal prefix (owner's snippet; supersedes the earlier bare/`v` question);
  - `%Y.%m%d` — **four-digit** year + month/day at build time, computed with plain `date`
    (runner default timezone; set `TZ=Asia/Manila` in the step if "today" should mean the
    owner's day — noted, not blocking);
  - `github.run_number` — exactly the `#N` in the workflow's Actions list. Behavior note
    (accepted with the spec): it also counts push/PR runs of this workflow;
  - `github.run_id` — the run's unique ID (stable across every job/attempt of the run).
    This resolves the earlier "runner ID" question: it is `run_id`, not `RUNNER_NAME`.
- **Single source:** computed once in `build-release` (the job that stamps the APK) and passed
  as outputs (`release_version`, `version_code`, `built_sha`) to `publish-release` — the tag
  and the APK's `versionName` can never diverge. (`run_number`/`run_id` are run-stable; the
  date is the only clock read, so compute-once also keeps the date consistent if a run spans
  midnight.)
- **versionCode** (Android needs a monotonic int ≤ 2,100,000,000 — the 4-digit-year name
  cannot be embedded): derived as `YYMMDD * 1000 + min(run_number, 999)` → `261206083` for
  the example (2-digit year on purpose). Monotonic within a day (run rises) and across days
  (+1000 step > max 999 runs/day); trivially above the current `33`.
- **Wiring:** `app/build.gradle.kts` already reads `APP_VERSION` / `APP_VERSION_CODE` env vars
  (fallback `1.16.2` / `33`) — the build step just exports them; **no Gradle changes needed**.
  The in-app Settings version line and the Security card pick it up automatically.
- **Release page:** tag = `VERSION` as written (e.g. `v.2026.1206.83.1762428582909`), title =
  the version, `--generate-notes`, assets = APK + AAB + `build/hardening/report.json`;
  `gh release create` with `contents: write` scoped to the publish job only. Tag points at
  `built_sha` (the exact commit the APK was built from). One-source default: the same string
  is the tag, the title and `APP_VERSION` (so the in-app version line shows the full
  `v.2026.1206.83.…`); stripping `v.` for `versionName` only is possible if preferred —
  noted, default is the literal string.
- **`run-name:`** nicety: `Release v.$(date…).${{ github.run_number }}` partial (run-name sees
  `run_number` but neither `run_id`'s shell date nor is the shell snippet expanded there —
  static prefix + run number only) — optional, cosmetic.

### 7.4 [DECIDE]s — status after the owner's snippet

- [RESOLVED: prefix — `v.` literal (owner snippet).]
- [RESOLVED: year — four-digit `%Y` (owner snippet).]
- [RESOLVED: "runner ID" — `github.run_id` (owner snippet; not `RUNNER_NAME`).]
- [RESOLVED-WITH-NOTE: "today" timezone — the snippet's plain `date` = runner default (UTC).
  If the date should be the owner's Manila day, the step sets `TZ=Asia/Manila`; one line,
  decided at implementation.]
- [DECIDE: **versionCode formula** — `YYMMDD*1000 + min(run_number,999)` (proposed in §7.3;
  2-digit year on purpose, Play's 2.1e9 cap) or a separate manual `APP_VERSION_CODE` input.]
- [NOTE: `run_number` counting push/PR runs (accepted with the spec) — if releases should
  number only release runs, the alternative is a counter file or `run_id`-derived value;
  the spec's "(ex. #83)" matches `run_number` as-is.]

### 7.5 Implementation delta (when approved)

1. `release.yml`: regroup inputs to the four tasks with the new defaults (§7.1); rename/merge
   jobs accordingly (`datasets` = suite+text+image stages+commits; `ci-and-sync` = ci→sync;
   `build-release` + version step + outputs; new `publish-release`); keep push/PR paths,
   checkout rules, gate chain, signing and hardening gates byte-compatible in behavior.
2. `build-release` gains a "Compute release version" step (shell per §7.3) exporting
   `APP_VERSION` / `APP_VERSION_CODE` to the gradle step and the outputs to `publish-release`.
3. `publish-release`: `gh release create` (or `softprops/action-gh-release`), `contents:
   write`, attach APK + AAB + hardening report.
4. Docs: `docs/main/setup.md` / `screens.md` version notes; canvas §7 becomes the record.
5. Tests: workflow YAML re-parses (pyyaml); `hardening_lanes.py` untouched; version shell is
   pure bash (unit-testable via a tiny extracted script if we want — optional).

*Status (2026-12-06): all of §7 implemented — four tasks with these exact defaults, version
step per the owner's literal spec (plain `date`, runner timezone; `versionCode` = the derived
`YYMMDD*1000 + min(run,999)`), new `publish-release` job (`gh release create` at
`built_sha`, artifacts attached), push/PR paths unchanged. See [`history.md`](history.md)
2026-12-06 entry.*
