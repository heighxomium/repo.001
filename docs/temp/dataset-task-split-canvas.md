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
The repo LICENSE explicitly excludes visual assets (Moonton IP; the source audit documents the
boundary), the API hands out proxied third-party URLs (`wsrv.nl/?url=…`), and MLBBDex's lane
art was already ruled out of its MIT grant earlier this year. Automatically pulling art is a
different act from curating it once — that is a policy call, not a code call. Everything else
above is mechanical.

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

- [DECIDE: **image source + licence** — fetch from the API's proxied URLs, keep manual
  curation with manifest-only tooling (F as the source policy), or a named third source? The
  LICENSE excludes visual assets; automation must not quietly widen the exposure.]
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
