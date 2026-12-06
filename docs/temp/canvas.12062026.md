# Canvas collection — 2026-12-06

**Date:** 2026-12-06 · **Status:** Current — planning artifacts, nothing built · **Tags:** canvas, api-study, heroes, items, maximization
**Related:** [`rone-api-maximization-plan.md`](rone-api-maximization-plan.md) · [`../main/data.md`](../main/data.md) · [`../main/screens.md`](../main/screens.md)

> Consolidated on 2026-12-06: the three canvases produced in this session now live here as
> Parts 1–3 (content verbatim apart from heading levels and one cross-link); Part 4 was added
> later the same day. The original files — `test-api-study-canvas.md`,
> `heroes-api-usage-maximization.md`, `items-api-usage-maximization.md` — are redirect stubs
> pointing to this file.

**Contents:**
1. [Part 1 — Test API study canvas](#part-1-test-api-study) — how to study the 62-file `test/` crawl: ideas A–H, pick A+D+F, 9-step plan, goal question
2. [Part 2 — Heroes API usage maximization](#part-2-heroes-api-usage) — applied / applicable / revamp for the Heroes group; reproduced detail-stage root cause; R1–R8 ladder
3. [Part 3 — Items API usage maximization canvas](#part-3-items-api-usage) — applied / applicable / revamp for items; reproduced dead "Upgrade of" badge; ideas + T1–T3 convergence
4. [Part 4 — Efficiency canvas](#part-4-efficiency) — app + dataset sourcing efficiency measured from `test/`: transfer utilization (detail 6% used), ≈160 KB removable asset weight, ≈1,200-call sourcing budget; T1–T3

---
<a id="part-1-test-api-study"></a>
## Part 1 — API study set (`test/`) — canvassing & study plan

*Merged from `test-api-study-canvas.md` on 2026-12-06.*

**Date:** 2026-12-06
**Status:** canvas / proposal, not executed. Nothing here changes `test/`, assets, producers, or Kotlin yet. This file is the plan to study from; study outputs get their own dated files (see §6).
**Skills used:** `brainstorming-and-planning` (`skills/brainstorming-planning/SKILL.md`, primary) + `json` (`skills/json/SKILL.md`, secondary — every file under study is JSON). Routing per `skills/readme.md`.
**Scope:** the committed study set in [`test/`](../../test/README.md) — human-readable copies of the documented Rone Arena API responses (`arena.fastapicloud.dev`, failing over to `arena.rone.dev`), fetched by `scripts/fetch_api_testdata.py` (workflow: **API study crawl**). Heroes under study: Suyou 126, Yu Zhong 95, Julian 116, Lukas 127, Hirara 133.
**Related:** [`test/README.md`](../../test/README.md) (provenance, path-is-the-route rule, refresh) · [`rone-api-maximization-plan.md`](rone-api-maximization-plan.md) · [`academy-api-maximization-plan.md`](academy-api-maximization-plan.md) · [`hero-ranking-implementation-canvas.md`](hero-ranking-implementation-canvas.md) · `docs/temp/history.md` §2026-12-06 (first crawl, 404 route fix).

> **Hard rule (from `test/README.md`):** every file under `test/` is generated. Study never hand-edits `test/` — refresh is `python3 scripts/fetch_api_testdata.py --out test` or dispatching the crawl from `main`. Study notes and any study tooling live outside `test/` (§6).

---

### 0. Canvass snapshot — what is actually in `test/` (verified 2026-12-06)

62 JSON files + `README.md`, ~2.0 MB. **20 endpoint templates** in 3 groups:

| Group | Templates | Files |
|---|---|---:|
| Heroes core collections (`/api/heroes`, `/rank`, `/positions`) | 3 | 3 |
| Heroes core per-hero (`/{id}` + `skill-combos`, `stats`, `counters`, `relations`, `trends`) | 6 | 30 (6 × 5 heroes) |
| Academy collections (`meta/version`, `roles`, `spells`, `emblems`, `equipment`, `equipment/expanded`, `heroes/catalog`) | 7 | 7 |
| Academy per-hero (`lane`, `teammates`, `builds?lane=…`, `win-rate/timeline?days=7&lane=…`) | 4 | 22 |
| **Total** | **20** | **62** |

Per-hero file count differs because `builds` is fetched for every lane the `lane` endpoint publishes, while `timeline` is fetched for the primary (first) lane only:

| Hero | Lanes (`lane.json` → `roadsort`) | `builds` files | `timeline` lane | Skills in `/{id}` |
|---|---|---|---|---|
| 95 Yu Zhong | Exp Lane | exp | exp | 1 group × 5 |
| 116 Julian | Jungle, Exp Lane | jungle, exp | jungle | 2 groups × 4 (base + enhanced) |
| 126 Suyou | Jungle | jungle | jungle | 1 group × 4 |
| 127 Lukas | Exp Lane, Jungle | exp, jungle | exp | 2 groups × 4 (base + beast form) |
| 133 Hirara | Jungle | jungle | jungle | 2 groups × 3 + 3 (two weapons) |

#### Shape facts verified in this checkout (the study starts here, not from zero)

- **Envelope is uniform on all 62 files:** `{code: 0, data: {records: [...], total: N}, message: "OK", traceID: null}`, and `total == len(records)` everywhere. No file breaks the envelope. (Study step 1 re-verifies this mechanically instead of trusting this snapshot.)
- **Two record wrappers coexist.** (a) CMS-style: `{_id, caption, configId, createdAt, createdUser, data, dynamic, id, linkId, sort, updatedAt, updatedUser}` — hero detail, skill-combos, roles. (b) Measured-style: `{_createdAt, _id, _updatedAt, data, id, sourceId}` — stats, counters, trends, builds, teammates, timeline, spells, emblems, equipment. Roster/rank/positions/catalog/lane/relations use a slimmer `{data: {...}}` (positions adds `id`) with a further nested `data.data` / `data.hero.data`.
- **Nesting is deep:** max depth 13 (`heroes/126.json`), 10 (`positions.json`, builds). The `json` skill's "flat beats deep, max 3–4 levels" is a property of *our* assets to aim for — upstream is what it is; projections flatten it.
- **Collections:** roster 133 (ids 1–133, descending), rank 133 (sorted by `main_hero_win_rate` descending), positions 133, catalog 133 (same id set as roster), equipment 184 plain vs 152 expanded (expanded ⊂ plain; 32 plain-only ids), spells 12, emblems 26, roles 7, meta/version 5 rows (latest `game_version` 2.1.18).
- **Per-hero measured files:** `stats`/`counters` each carry `sub_hero` (5, with per-match-length win rates) + `sub_hero_last` (5, slimmer); they differ only in `camp_type`/`match_type` (`"1"` ally side vs `"0"` enemy side — semantics already verified in `build_hero_enrichment.py`) and the `sub_hero` lists. `teammates` is the full ~132-row pairing matrix with a slimmer item shape (`heroid`, `hero_win_rate`, `increase_win_rate` only) and `main_hero_pick_rate` instead of `main_hero_appearance_rate`. `trends` = 7 daily points (`2026-11-28`…`2026-12-04` in this crawl). `builds` = 3 builds per lane, each `{equipid[3], skillid, runeid, emblem, battleskill, new_rune_skill[3], build_pick_rate, build_win_rate}`. `timeline` = 6 match-length buckets (10–12 min … 20+) + `total_win_rate`.
- **Known traps already visible** (full hunt list in §5): numbers as strings (`difficulty: "50"`, `abilityshow: ["60",…]`, `bigrank: "101"`), inconsistent spellings (`bigrank` vs `big_rank`; `appearance_rate` vs `pick_rate`), Chinese `hero_name` in builds/timeline (肃游, 翀, 尤利恩, 卢卡斯, 彼良良) vs English `name` in hero detail, HTML `<font color=…>` markup inside every skill/spell/equipment description, `@__data.skillname1` reference tokens in spells (real name under `data.__data.skillname` — producer already handles this), trailing `""` empty entry in `roadsort` lists, `null`/`""`/`[]` used inconsistently for "absent" (`heroskin: null`, `painting: ""`, `recommendmasterplan: []` on the same hero), and one suspicious build slice (127 jungle build[1]: `build_win_rate` 0.063 vs 0.599/0.596 for its siblings).
- **IDs link across files:** every `equipid` used in builds resolves in both equipment files; build `skillid`s resolve in spells; `target_hero_id` in relations/roster and every `sub_hero.heroid` point into the 1–133 roster. Whether *all* links resolve (rune/emblem ids, `new_rune_skill`, combo `skill_id`s) is a study question, not yet verified.

#### Who already consumes what (so study doesn't re-derive settled semantics)

| Endpoint(s) in `test/` | Producer today | Output |
|---|---|---|
| `/api/heroes/rank` | `build_hero_rankings.py` (one slice: all ranks / 7 days / en) | `heroes/ranking.json` → `rankings` |
| `/api/heroes/{id}`, `/skill-combos` | `build_hero_enrichment.py` (detail) | `heroes/skills.json` |
| `/stats`, `/counters`, `/relations` | `build_hero_enrichment.py` (matchups; `camp_type` direction verified) | `heroes/synergies.json` |
| `/trends` | `build_hero_enrichment.py` (trends) | `heroes/ranking.json` tier snapshot |
| `/api/heroes`, `/positions`, `/academy/heroes/catalog` | enrichment **audit stage only** (report, writes nothing) | — |
| `/academy/{spells,emblems,roles,meta/version}` | `build_academy_assets.py` | `academy/reference.json` |
| `/academy/equipment` + `/expanded` | `build_academy_assets.py` (merged) | `academy/equipment.json` |
| `/academy/heroes/{id}/lane`, `/builds`, `/win-rate/timeline` | `build_academy_assets.py` (builds per lane; timeline primary lane, `days=7`) | `heroes/academy.json` |
| `/academy/heroes/{id}/teammates` | **deliberately not fetched** by producers (full matrix deemed redundant with the top-5 matchups slices) | — (study-only in `test/`) |

Full endpoint→asset→consumer reasoning lives in the two maximization plans; this canvas only needs the map so study questions can be phrased as "confirm / refute / fill the gap", never "what is `camp_type`?" from scratch.

---

### 1. Clarify (brainstorming Phase 1) — what we know, what is still `[DECIDE]`

- **Goal:** study the 62 committed responses *without a live call* (`test/README.md` purpose statement). Study **for what decision** is still open — see the converging question in §3. Everything else in this plan branches on that answer.
- **Who:** future-you / a future AI builder working in this repo. The output must be usable without re-opening all 62 files: indexed, cross-linked, with examples.
- **Constraints:** offline study from `test/` only (no live calls during study); never hand-edit `test/`; provider terms/attribution apply to anything derived that ships (`test/README.md`, history §2026-12-05 attribution gaps); keep app runtime offline-first — study findings feed producers/assets, never a runtime Rone client.
- `[DECIDE: primary goal — build-ready contracts, coverage audit, meta/content learning, or data-quality validation]` (§3)

Plain-language note: in this canvas an **endpoint card** is a short reference page for one endpoint template (what it returns, field by field, with one example). It is a document, not an app screen. App-screen terms (Screen/Card/Detail Screen) from the skill are not used for study outputs.

---

### 2. Diverge (brainstorming Phase 2) — eight ways to study `test/`

- **Idea A — Shape Atlas (endpoint cards)**
  - **What it is:** one card per endpoint template (20): route, query params, envelope, record wrapper, field table (name/type/required/example/notes — the `json` skill's schema-contract table), one trimmed example, and "same as / differs from" links to sibling endpoints.
  - **Pros:** directly serves the stated purpose ("studying endpoint shapes"); reusable by every later producer/DTO decision; each card is independently finishable.
  - **Cons:** slow if done for all 20 up front; cards go stale on re-crawl unless dated.
  - **Best for:** "I need to build against these shapes next."

- **Idea B — One-hero vertical slice**
  - **What it is:** read every file for ONE hero end-to-end (start with 126 Suyou — jungle-only, single skill group, simplest), narrate how the files corroborate each other, then use it as the worked example for the other four.
  - **Pros:** fastest path to real understanding; exposes cross-file links naturally; small first deliverable.
  - **Cons:** one hero is not representative (Julian/Lukas/Hirara have 2 skill groups; Yu Zhong has 5 skills) — findings must be re-checked per hero.
  - **Best for:** learning by reading one complete story first.

- **Idea C — Cross-hero comparison matrix**
  - **What it is:** same endpoint across all 5 heroes side by side: lane matrix, builds per lane, trends curves, timeline curves, skill-group differences. Separates "constant shape" from "hero-specific content".
  - **Pros:** shows what a parser must handle generically vs per-hero; small N (5) makes it tractable.
  - **Cons:** needs the atlas shapes first, or the matrix drowns in wrapper noise.
  - **Best for:** "what varies, what is always the same?"

- **Idea D — Anomaly & data-quality hunt**
  - **What it is:** a mechanical sweep over all 62 files: envelope/total checks, type census (string-numbers, mixed types per field), empty-vs-null census, `@…` template tokens, HTML in text fields, Chinese-vs-English names, spelling splits (`bigrank`/`big_rank`), outlier slices (127 jungle build win rate 0.063), trailing `""` in lists, duplicate ids.
  - **Pros:** cheap, scriptable, high value before trusting any field; produces a concrete fix/ignore list per finding.
  - **Cons:** says what is *odd*, not what anything *means*; needs a human/producer decision per finding.
  - **Best for:** "can I trust this data, and where are the traps?"

- **Idea E — ID-linkage graph**
  - **What it is:** resolve every cross-reference: `hero_id`/`heroid`/`main_heroid`/`target_hero_id`/`sub_hero.heroid` → roster/catalog; `equipid` → equipment + expanded; `skillid`/`battleskillid` → spells; `runeid`/`emblem` → roles/emblems; combo `skill_id`s → hero-detail skills. Report dangling refs and id-space collisions (the failure mode behind the hero/item remediation plan).
  - **Pros:** catches the exact bug class this repo has already been bitten by; verifies joins a producer would rely on.
  - **Cons:** only as good as the id fields it enumerates; needs the atlas to know where ids hide (some are nested 5+ levels).
  - **Best for:** "if I join these files, what breaks?"

- **Idea F — Producer coverage audit**
  - **What it is:** replay `test/` through the eyes of the three producers: for each endpoint, which fields are projected, which dropped, which deliberately unused (`teammates`, audit-only endpoints), and does the projection still match the study files field-for-field?
  - **Pros:** prevents re-deriving settled semantics (`camp_type`, `@__data` tokens, fraction units); finds drift between study set and producer assumptions early.
  - **Cons:** answers "does the app use it?" not "what else could it do?".
  - **Best for:** "are we wasting or misreading any of this?"

- **Idea G — Contract drafting (schema → DTO/projection sketches)**
  - **What it is:** turn the atlas into buildable contracts: per-endpoint field tables frozen as "required/optional/enum", plus sketched Python projections and/or Kotlin DTOs with safe defaults and unknown-key tolerance (per `json` + `api-networking` skills).
  - **Pros:** the only idea whose output is directly buildable by another AI without guessing.
  - **Cons:** premature before the goal is picked; contracts for endpoints nobody will build against are waste.
  - **Best for:** "next step is code — make it unambiguous."

- **Idea H — Meta/content reading**
  - **What it is:** study the *game content*, not the shapes: what builds/timelines/teammates say about the 5 heroes' current meta, lane fits, and power curves (e.g. Julian jungle timeline starts 0.564 at 10–12 min and decays; Lukas exp timeline climbs late).
  - **Pros:** the only idea that teaches MLBB judgment; feeds guides/content decisions.
  - **Cons:** rates are a 7-day crawl snapshot — content conclusions expire; says nothing about parser correctness.
  - **Best for:** "what does this data say about the heroes?"

Also considered: **re-crawl diffing** (study drift between two crawls) — deferred: it needs a second crawl (a live call) and belongs after the first study pass, listed under Future Ideas in §4.

---

### 3. Converge (brainstorming Phase 3) — recommendation and the one open decision

Groupings: **describe** (A atlas, B slice, C matrix) · **verify** (D anomalies, E linkages, F coverage) · **build on** (G contracts) · **interpret** (H meta).

| Option | Effort | Complexity for reader | Maintenance | Best if… |
|---|---|---|---|---|
| A+D+F combo (atlas → anomaly sweep → coverage audit) | Medium | Low (cards + findings list) | Low (dated, per crawl) | Goal is understanding + trust before any building |
| B then A (slice first, generalize after) | Low first step | Low | Low | You learn best from one complete example |
| G contracts first | Medium | Medium | Medium (contracts must track producers) | Next step is definitely code |
| H meta reading | Low | Low | High (expires with each crawl) | Goal is content/guides, not code |

**My pick: A + D + F, in that order, with B as the worked example inside A.** The atlas serves the stated purpose of `test/`; the anomaly sweep is cheap insurance before trusting fields; the coverage audit keeps study honest against the three existing producers instead of re-inventing their semantics. C and E fold into A/D as checks rather than standalone efforts. G and H become the natural Phase 2 once the goal below is answered.

**The one decision everything branches on — what is this study *for*?**

- **(1) Build-ready contracts** — next step is producer/DTO/app work → weight G right after A.
- **(2) Coverage audit** — next step is deciding what to use/drop/expand → weight F first.
- **(3) Meta/content learning** — next step is guides/builds judgment for the 5 heroes → add H and C.
- **(4) Data-quality validation** — next step is trusting/re-crawling with confidence → weight D+E first.

Default if you say "you pick": **(4) then (2)** — validate, then audit — because both are prerequisites for (1) and (3) and neither requires new code.

---

### 4. Plan (brainstorming Phase 4, Template B adapted to study)

**1. One-sentence goal:** Produce a dated, indexed study of the 62-file `test/` set — endpoint shapes, anomalies, and producer coverage — that a future session can build from without re-reading the raw JSON. `[DECIDE: append the §3 goal choice]`

**2. Reader flow:** Open study index → pick an endpoint card → see field table + trimmed example → follow "differs from" links to sibling endpoints → check anomaly findings for that endpoint → check coverage row for its producer status.

**3. Output map (where each study output lives — never in `test/`):**

- `docs/temp/test-api-study-canvas.md` — this canvas (index + plan).
- `docs/temp/test-api-study-atlas.md` — endpoint cards (Idea A), one section per template, B-slice hero (126) as the running example.
- `docs/temp/test-api-study-findings.md` — anomaly hunt results (Idea D) + linkage results (Idea E): finding, evidence file+field, verdict (fix in producer / tolerate in parser / ignore upstream quirk).
- `docs/temp/test-api-study-coverage.md` — coverage audit (Idea F): endpoint → producer projection → asset → consumer, field-level drop list.
- `[DECIDE: scripts/study_test_api.py + tests — only if a mechanical sweep is wanted repeatably; otherwise one-off commands recorded in findings]`

**4. Data needed:** only `test/api/**` (62 files) + the three producers (`build_hero_rankings.py`, `build_hero_enrichment.py`, `build_academy_assets.py`) as the "already decided" reference. No live calls.

**5. Edge cases the study must answer explicitly:** `null` vs `""` vs `[]` vs missing per field · string-numbers (`"101"`, `"50"`) · `@__data.*` tokens · `<font>` HTML in descriptions · Chinese `hero_name` (builds/timeline) vs English `name` (detail/catalog) · `bigrank` vs `big_rank`, `appearance_rate` vs `pick_rate` · `camp_type`/`match_type` values beyond `"0"`/`"1"` · `sub_hero` vs `sub_hero_last` semantics · 2-group skills (Julian/Lukas/Hirara) and duplicate passive ids · trailing `""` in `roadsort` · plain-only equipment ids (32) · 127-jungle build outlier · `traceID: null` on every file · rates are 0–1 fractions, `increase_win_rate` is a delta in the same units.

**6. Out of scope for v1:** hand-editing or restructuring `test/` · live re-crawl/diffing (Future Idea) · new producer features or asset changes · Kotlin DTOs (until §3 goal = 1) · meta/content conclusions presented as current beyond this crawl's dates · expanding beyond the 5 study heroes.

**7. Build order (study steps, easiest first):**

- [ ] **Step 0 — Mechanical validation sweep (Idea D, part 1):** every file parses; envelope uniform; `total == len(records)`; record counts per template match §0. Record the command used so it is repeatable.
- [ ] **Step 1 — Atlas cards for the 3 collections + envelope** (`roster`, `rank`, `positions`): wrapper anatomy (`data` → `data.data`), ordering guarantees (roster id-desc, rank win-rate-desc — verify, don't assume).
- [ ] **Step 2 — B-slice: hero 126 end-to-end** across its 10 files; draft the card format from this example (detail, stats vs counters diff, trends, combos, lane, builds, timeline, teammates, relations).
- [ ] **Step 3 — Atlas cards for the remaining Heroes per-hero templates**, generalized from the slice; note every place 95/116/127/133 differ from 126 (skill groups, counts).
- [ ] **Step 4 — Atlas cards for Academy collections** (equipment plain vs expanded field diff, spells `__data` indirection, emblems, roles, meta/version multi-row shape).
- [ ] **Step 5 — Anomaly hunt complete (Idea D, part 2):** type census + empty-value census + outlier checks; findings doc with verdicts.
- [ ] **Step 6 — Linkage check (Idea E):** all id joins enumerated in §2; dangling-ref list (expected: none for equipment/spells/hero ids — prove it).
- [ ] **Step 7 — Coverage audit (Idea F):** endpoint×producer×field-drop table; explicit verdict on `teammates` and the audit-only endpoints (keep study-only, or propose a consumer).
- [ ] **Step 8 — `[DECIDE by §3 goal]`** contracts (goal 1) / expansion proposals (goal 2) / meta notes (goal 3) / re-crawl readiness checklist (goal 4).

**Future ideas (not v1):** two-crawl diffing to measure churn (rates/dates) vs stability (CMS fields); extending the study hero set beyond the current 5 via `--heroes` on the crawl; promoting the Step-0 sweep into a permanent `scripts/` validator with tests.

---

### 5. Questions the study must close (seed list — extend during Steps 0–7)

1. Is `traceID` always `null` in the study set, or is that an artifact of these endpoints? (Parser must not depend on it either way.)
2. What exactly do `camp_type`/`match_type` encode beyond the verified `"1"` ally / `"0"` enemy pairing split, and is `sub_hero_last` "last week's top 5" or a second slice?
3. Why do builds/timeline publish Chinese `hero_name` while detail/catalog publish English `name` — which do producers/consumers use, and is there a locale parameter (`?lang=en` is used on rank/detail) that changes it?
4. Is 127-jungle build[1] `build_win_rate` 0.063 a real (tiny-sample) slice or an upstream defect — what do its pick rate and sibling builds imply?
5. Which equipment ids are plain-only (32), and does the merged `academy/equipment.json` keep or drop them?
6. Do `new_rune_skill` and combo `skill_id`s resolve anywhere else in the set, or are they display-only references?
7. For 2-group heroes, which group do producers publish (or both), and how are duplicate passive skill ids (11640, 12740, 13380) handled?
8. Are `roadsort`'s trailing `""` and `sortlabel`'s trailing `""` structural (second-slot-empty) — i.e. must parsers filter empties rather than index [1]?

---

### 6. Confirm (brainstorming Phase 5)

Does this plan look right? If yes, I can turn it into a build prompt for your builder AI. If not, tell me what to change — one thing at a time.

**Converging question (one decision):** study for **(1)** build-ready contracts, **(2)** coverage audit, **(3)** meta/content learning, or **(4)** data-quality validation? My default if you say "you pick": (4) then (2), with the atlas (A) as the backbone either way.

---

<a id="part-2-heroes-api-usage"></a>
## Part 2 — Heroes API usage — maximization analysis (applied / applicable / revamp)

*Merged from `heroes-api-usage-maximization.md` on 2026-12-06.*

Date: 2026-12-06 · Scope: **Heroes endpoint group first** (Academy group later).
Grounded in: `test/api/heroes/*` study capture (11 endpoints incl. `compatibility`, 33 files),
the three producers (`scripts/build_hero_rankings.py`, `scripts/build_hero_enrichment.py`,
`scripts/validate_assets.py`), the bundled sidecars under `app/src/main/assets/heroes/`, and the
Kotlin consumers (`ui/model/Models.kt`, `ui/screens/HeroDetailScreen.kt`, `HeroesScreen.kt`,
`AcademyComponents.kt`). Planning baseline that this audit extends:
[`rone-api-maximization-plan.md`](rone-api-maximization-plan.md) (2026-12-05, incl. §10 record).
Skill grounding per `skills/readme.md`: primary `codebase-quality-review` (evidence-first audit),
secondary `api-networking` (contract reading); the JSON rules from `skills/json` apply to any
schema change below.

---

### 1. Executive answer

| | Summary |
|---|---|
| **Currently applied** | 6 of 11 Heroes endpoints feed shipped features: `rank` (tier snapshot + rankings block), `detail` + `skill-combos` (skills enrichment — pipeline runs, **current bundle carries no enrichment**, see R1), `stats` + `counters` (measured matchups with per-pair deltas), `trends` (7-day chart + sparklines). `roster` + `positions` feed an audit-only stage. `relations` and `compatibility` feed nothing. Two bundled sidecars are dormant in the UI: `stats.json` (base stats) and the pick/ban half of `trendDays`. |
| **Can be applied** | Ten concrete opportunities, most with fixtures already in `test/`: anti-synergy rows (`stats.sub_hero_last`, dropped today), pick/ban trend series (bundled, unplotted), `/relations` designer graph (unfetched), per-pair duration buckets (`min_win_rate*`, unparsed), `rank` rows' embedded `sub_hero` pairings (unparsed), skill `<font>` markup, per-pair rate context, upstream position labels, remote art URLs, and a per-bracket rank matrix (the biggest one — R2). |
| **Improvements / revamp** | R1 detail-stage repair (root causes **reproduced** below — 2 parser fixes unlock enrichment for ~133 heroes and already-shipped UI), R2 rank-scope matrix, R3 chart windowing, R4 render base stats, R5 attribution compliance, R6 data-quality guards, R7 pipeline resilience (per-hero skip instead of whole-stage abort), R8 schema tidy-up. |

---

### 2. Endpoint coverage map (Heroes group)

Status: ✅ live in UI · 🔶 produced/bundled but UI-dormant or stage-degraded · 🧪 audit-only · ✖ unused.

| Endpoint | Response slice used | Producer / stage | Lands in | UI surface | Status |
|---|---|---|---|---|---|
| `GET /api/heroes/rank` (all/7d/en) | `records[].data.{main_heroid, main_hero_win_rate, main_hero_appearance_rate, main_hero_ban_rate}` | `build_hero_rankings.py` | `heroes/ranking.json` → `rankings` block (composite/winRate rank, tiers, `lowSample`, scope/provenance) + overlay onto tier snapshot | Hero Detail META STANDING (ranks, meta score, low-sample note); Heroes list sorts META/Win/Pick/Ban, rank badge, tier chips | ✅ |
| `GET /api/heroes/{id}` (detail) | `hero.data.heroskilllist[0].skilllist` (`skillid`, `skillcd&cost`, `skilltag`), `recommendlevel` | `build_hero_enrichment.py --stage detail` | `skills.json` per-skill `skillId`/`cdCost`/`tags` + `skillOrder` | SkillsCard: CD/cost chips, tag chips, "Priority …" subtitle, enrichment provenance | 🔶 **degraded** — pipeline present, current bundle has none of these keys (R1) |
| `GET /api/heroes/{id}/skill-combos` | `records[].data.{title, desc, skill_id}` | same detail stage | `skills.json` → `combos[]` | Overview COMBOS list | 🔶 same (projection itself works: 2 combos/hero verified) |
| `GET /api/heroes/{id}/stats` (camp 1, allies) | `sub_hero[]` (5 rows: `heroid`, `increase_win_rate`) | `--stage matchups` | `synergies.json` → `synergies`/`goodWith`/`bestPartners` + `winRateDelta` | Matchups GOOD WITH tiles with signed deltas | ✅ |
| `GET /api/heroes/{id}/counters` (camp 0, enemies) | `sub_hero[]` (beats) + `sub_hero_last[]` (loses to) | `--stage matchups` | `synergies.json` → `counters`/`goodAgainst`, `counteredBy`/`badAgainst`, provenance, `legacyMatchup` | Matchups COUNTERS / COUNTERED BY, one provenance card | ✅ |
| `GET /api/heroes/{id}/trends` | `win_rate[]` 7 daily `{date, win_rate, app_rate, ban_rate}` | `--stage trends` | `ranking.json` hero rows → `trendDays[7]`, `patchTrend`, window/updated/attribution | Stats tab TrendChart (win rate only), Heroes grid sparkline + trend arrows | ✅ (`app_rate`/`ban_rate` bundled but unplotted — 🔶) |
| `GET /api/heroes` (roster) | `hero_id`, `hero.data.name` | `--stage audit` | stdout report only | — | 🧪 |
| `GET /api/heroes/positions` | nested `roadsort`/`sortid` titles | `--stage audit` | stdout report (lane mismatches) | — | 🧪 |
| `GET /api/heroes/{id}/relations` | `relation.{assist,strong,weak}.target_hero_id` | none | — | — | ✖ |
| `GET /api/heroes/{id}/compatibility` | — (byte-identical alias of `/stats`) | none (deliberate) | — | — | ✖ |
| `GET /api/heroes/rank` variants (days/rank/sort) | same shape, other scopes | pinned to all/7d/win_rate/desc | `scope {days:7, rank:all}` | — | ✖ matrix (→ R2) |

Fields inside responses that **no one reads today** (all verified in `test/`):
`rank` rows' `sub_hero[]` (5 pairing rows/hero, 133/133, with deltas + art URLs) and `main_hero` art;
`stats`/`counters` rows' `min_win_rate6…min_win_rate20` duration buckets, `hero_appearance_rate`,
`hero_win_rate`, `main_hero_channel`, `bigrank`; detail inner `abilityshow`, `story`, `tale`,
`heroskin`, `recommendmasterplan`, `recommendlevellabel`, art/label fields (`head`, `painting`,
`squarehead*`, `roadsort*`, `sort*`), per-skill `skillvideo`; `<font color=…>` markup inside every
`skilldesc`; relations `0`-padding.

---

### 3. Currently applied — what the app does with it today

**Rank & tier pipeline** (`build_hero_rankings.py` → `ranking.json` `rankings`):
achedon12/mlbb formula (`formulaId: achedon12-mlbb-tier-list-v1`) — raw score
`win% + ban%*0.25`, pick-rate-shrunk adjusted score, tier thresholds S+≥56 / S≥53 / A≥50.5 / B≥48,
`lowSample` when pick% < 0.3 or shrinkage ≥ 2 pts, composite + win-rate ranks, full provenance
(`scope`, `sourceEndpoint`, `generatedAt`, reliability rules). Kotlin overlays it on the tier
snapshot (`Models.kt` `JsonLoader`): `hasTrackedData` marks measured rows, `hasLiveStats` falls
back to placeholder-sniffing for older downloaded generations. Surfaces: META STANDING meters and
ranks, meta score, low-sample note, "#N" badge, four sorts, sparkline arrows.

**Matchups pipeline** (`--stage matchups` → `synergies.json`): direction is asserted at parse time
(`/stats` must be camp 1, `/counters` camp 0; beaten = positive `/counters` rows; loses-to =
negative `sub_hero_last` rows). Publishes 7 lists + `winRateDelta` (15 measured pairs/hero: 5+5+5)
+ provenance (`matchupDataSource/Window/Rank/Updated`, source URL) and keeps the retired curated
lists in `legacyMatchup` for one release. UI: Matchups tab renders GOOD WITH / COUNTERS /
COUNTERED BY with a signed delta on every tile (`LinkedHeroTile`), one source card,
`countersReason` when present (5/133 today), and empty states where data is absent.

**Trends pipeline** (`--stage trends`): daily `trendDays` (win/pick/ban) + real `patchTrend`
(last − first of the 7-day window) replacing the old `0.0` placeholder. UI: TrendChart on Stats
tab (win rate only, fixed y-window — R3), sparkline + arrow in Heroes grid.

**Skills/combos pipeline** (`--stage detail`): exists end-to-end (producer → `skills.json` keys
→ `Models.HeroSkill.skillId/cdCost/tags`, `Hero.combos`, `Hero.skillOrder`, `skillPriorityLabels`
→ SkillsCard chips + "Priority Ultimate › Skill 1 › Skill 2" + COMBOS section + provenance line),
**but the bundled `skills.json` carries none of the enrichment keys**: 537 skills all
`{name, type, description}`, 0/133 heroes with `combos`/`skillOrder`. The 2026-12-05 run's detail
stage aborted mid-run and left the file untouched (`docs/main/data.md` §9; `rone-api-maximization-plan.md` §10).
Root cause **reproduced against `test/` fixtures** — see R1.

**Dormant but bundled:** `stats.json` (8 base stats/hero, parsed into `Hero.stats`, no screen renders
it); `trendDays[].pickRate/banRate` (chart plots win rate only); `winRateDelta` is fully consumed.

**Deliberate exclusions (correct):** `/compatibility` (byte-identical `/stats` alias);
`teammates` does not exist under `/api/heroes/` (Academy route only — historical 404);
relations fetched by nothing (audit stage cross-checks roster/positions instead).

---

### 4. What can be applied (unused response content → features)

Effort tags: [producer] = script stage change · [UI] = Kotlin only · [data] = sidecar/schema change.

| # | Opportunity | Evidence in `test/` | Feature it enables | Effort |
|---|---|---|---|---|
| A | **Anti-synergy rows** — `stats.sub_hero_last` (5 negative-delta allies/hero, 665 rows total) are parsed by `_pairing_rows` but never projected (`project_matchups` reads only `stats.sub_hero` for allies) | sign census: all 5 study heroes, 5/5 negative rows | 4th Matchup group "AVOID WITH" (or widen GOOD WITH to 10), deltas already in `winRateDelta` shape | [producer]+[UI] |
| B | **Pick/ban trend series** — `trendDays[].pickRate/banRate` bundled 133/133 | `trends.win_rate[]` carries `app_rate`/`ban_rate` | TrendChart series toggle (Win/Pick/Ban); same axis plumbing | [UI] |
| C | **`/relations` designer graph** — `relation.{assist,strong,weak}.target_hero_id` (2–4 ids, `0`-padded) | `126/relations.json` etc. | (i) `stage_audit` cross-check vs measured lists, (ii) "officially strong/weak vs" chips on Matchups, (iii) quiz/lesson content | [producer]+[UI] |
| D | **Per-pair duration buckets** — `min_win_rate6…min_win_rate20` (+ `hero_appearance_rate`/`hero_win_rate`) on every `sub_hero` row of `/stats` and `/counters` | `sub_hero[0]` has 8 bucket keys | "This pairing is strongest 12–14 min" context lines; confidence display | [producer]+[UI] |
| E | **`rank` rows' embedded `sub_hero`** — 5 pairing rows/hero (id + delta + head art), 133/133 | `rank.json` `sub_hero[0]` | free cross-check of `/stats` synergies; redundancy detection | [producer] |
| F | **Skill `<font color>` markup** — every `skilldesc` carries `<font color=…>` HTML | 100% of skills in study heroes | colored keyword spans in SkillsCard (parse 2–3 tags, ignore unknown) | [UI] |
| G | **Per-pair rate context** — `hero_win_rate`/`hero_appearance_rate` on pairing rows | `/stats` `sub_hero[]` | "delta +3.4 pp over 6.2k games, 12% pick" on tiles — trust signal | [producer]+[UI] |
| H | **Upstream position labels** — `roadsort`/`sortid` nested titles (audit already parses them) | `positions.json` | second-opinion lane/role chips; catalogue self-heal suggestions | [producer] |
| I | **Remote art URLs** — `head`/`painting`/`squarehead*` via `wsrv.nl` proxy | roster/detail `hero.data` | portrait fallback chain (licence review first — Moonton art) | [data] ⚠️ |
| J | **Rank-scope matrix** — `/rank` accepts days × rank bracket × sort; we ship one slice | endpoint contract | per-bracket tier lists (e.g. Mythic 7d vs All 30d) — see R2 | [revamp] |

Not worth chasing (empty or duplicate in every sample): `heroskin` (null), `recommendmasterplan` ([]),
`tale`/`story` (empty in study set — re-check on a lore-bearing hero before building anything),
`skillvideo` (""), `main_hero_channel`/`bigrank` (scope metadata duplicates of sidecar provenance).

---

### 5. Improvements & revamp

#### R1 · Repair the detail stage (highest value, smallest change) — **root cause reproduced**

Running `project_skills` from `scripts/build_hero_enrichment.py` against the `test/` payloads:

```
hero  95: RoneError skillid 9550 does not map to a known slot   (project_combos OK: 2)
hero 116: OK — 4 skills, skillOrder=[1, 3, 2]                  (project_combos OK: 2)
hero 126: RoneError skillid 12670 does not map to a known slot (project_combos OK: 2)
hero 127: OK — 4 skills, skillOrder=[3, 1, 2]                  (project_combos OK: 2)
hero 133: RoneError skillid 13380 does not map to a known slot (project_combos OK: 2)
_skill_level('0')   → RoneError recommendlevel must be a positive integer
_skill_level('2/1') → RoneError recommendlevel entry '2/1' must be an integer
```

Two independent hard-abort paths, both inside `project_skills`, and `stage_detail` has no
per-hero exception boundary — **the first failing hero aborts the whole stage**, which is exactly
the "detail stage failed at validation, file left untouched" in plan §10:

1. **Slot map too narrow / wrong axis.** `SKILL_SLOT_BY_SUFFIX = {40: Passive, 10: S1, 20: S2, 30: Ultimate}`
   assumes suffix semantics that upstream does not follow: 95's passive is `9550` and its ultimate
   `9540`; 126's kit is `12670/12610/12630/12650`; 133's passive is `13380`. A suffix the map misses
   raises; worse, where the map *matches* it can mislabel (95's `9540` → "Passive").
2. **`recommendlevel` is not a clean int list.** Sample: `['2','3','1','0','2/1']` — `'0'` and
   `'2/1'` both raise in `_skill_level` even when slots map fine.

Fix direction (keeps the "skip rather than mis-align" doctrine):
- derive the slot label from the sidecar entry's existing `type` (positional match is already
  count-guarded) or from kit order, not from `skillid % 100`; treat suffixes as opaque ids;
- lenient `recommendlevel`: drop `'0'`, expand `'2/1'` to `[2,1]` (or drop compound entries);
- add a per-hero try/except in `stage_detail` (skip + warn, like the count-mismatch path) so one
  hero can never zero out 133 (pairs with R7).
- [DECIDE] heroes whose group-0 count ≠ sidecar count (133: 3 vs 4 — the ult lives in `heroskilllist[1]`)
  stay skipped, or a follow-up fills missing slots across form groups.

Verified after-fix output for the working heroes: 116/127 already produce full skill metadata +
skillOrder; `project_combos` works for **all five** study heroes (2 titled combos each). Kotlin and
the bundle schema are ready (`Models.kt` comments explicitly anticipate a generation before/after
enrichment) — R1 is producer-only plus a rerun of `--stage detail` (+ combos merge) for 133 heroes.

#### R2 · Rank-scope matrix (revamp, biggest feature unlock)
`/rank` is parameterized (days × rank bracket × sort); we ship exactly one slice
(`days=7&rank=all&sort=win_rate`). The plan §4 already scoped the matrix: per-scope calculator
review (tiers are scope-sensitive), `rankings` keyed by scope, UI switcher (e.g. "All ranks 7d /
Mythic 7d / All 30d"), asset size +133 rows per scope (~25 KB). `validate_assets.py` and
`DatasetStore` scope assertions (`{rank: all, days: 7}`) must grow with it.

#### R3 · Chart windowing
TrendChart uses a fixed 40–60% y-window (`docs/main/data.md` §9) — heroes outside the band (the
~46% or ~53% tails) plot clipped. Auto-fit to data ± padding, or clamp with a visible marker.

#### R4 · Render `stats.json`
Parsed into `Hero.stats` and never shown. A compact base-stats bar set (HP/attack/defense + growth)
on the Stats tab is pure UI over existing data.

#### R5 · Attribution compliance (open item from history, Rone terms)
(a) Heroes list rates and the Settings dataset card show no Rone credit (terms require visible
credit wherever the data is shown); (b) the sentence shown and written into `attribution` fields
predates the current terms ("Data from [Rone Arena API](https://arena.rone.dev). Game data © Moonton."
is the prescribed form); (c) `rone_client.py` User-Agent still lacks a contact address.
One code + data pass over `ATTRIBUTION` constants, `ProvenanceLine` strings, and regenerated assets.

#### R6 · Data-quality guards
127-jungle build[1] `build_win_rate 0.063` (siblings ≈ 0.60) — display "n/a" or exclude below a
sample floor; numeric strings (`abilityshow`, `difficulty`); `0`-padding in relation arrays (filter
on ingest); Chinese `hero_name` in Academy builds (join by id only — already the rule);
stats-vs-counters `main_hero_pick_rate` vs `main_hero_appearance_rate` naming drift (canonicalize
on projection).

#### R7 · Pipeline resilience (ops)
`--stage detail/matchups/trends` loop has no per-hero boundary: one bad payload fails the stage and
loses all work for that sidecar (run #302). Skip-and-warn per hero + an end-of-run summary
(enriched / skipped / failed) + a nonzero exit only when the failure rate exceeds a threshold.
Additionally: point `CapturedSource` at `test/api/heroes/**` shape in producer tests so fixture
drift fails in CI before a live run.

#### R8 · Schema tidy (only together with a version bump)
`legacyMatchup` was kept "for one release" — schedule its removal after the measured swap has been
reviewed; seven parallel relationship keys (`counters/counteredBy/synergies/bestPartners/goodAgainst/
badAgainst/goodWith`, two spellings of the same three lists) could converge on one naming set in a
`schemaVersion` bump (`skills/json`: one shape per thing).

---

### 6. Suggested ladder (impact × effort)

1. **R1** (producer, ~small) — unlocks already-shipped UI for 133 heroes; do with **R7** since both
   live in `build_hero_enrichment.py`.
2. **A + B + F** (small) — anti-synergy group, chart series toggle, skill colors: visible wins on
   existing screens.
3. **R5** (compliance) + **R3/R4/R6** (hygiene).
4. **R2** (revamp) once the calculator-per-scope review is accepted.
5. **C / D / G / E / H** as study-driven follow-ups; **I** only after a licence note lands in
   `docs/main/data.md`.

### 7. Decisions

- [DECIDE: R1 slot fix — derive slot labels from sidecar `type` positionally (recommended), or
  learn a per-hero suffix map?]
- [DECIDE: 133-style form heroes — enrich group-0 only (skip until counts match), or cross-fill
  missing slots from `heroskilllist[1]`?]
- [DECIDE: anti-synergy (A) as a fourth Matchup group, or merged into GOOD WITH as a 10-row list?]
- [DECIDE: R2 scope matrix — which (days × rank) pairs ship in the app bundle?]
- [DECIDE: R8 `legacyMatchup` removal — which release is "one release" up?]

---

<a id="part-3-items-api-usage"></a>
## Part 3 — Items API usage — maximization canvas (applied / applicable / revamp)

*Merged from `items-api-usage-maximization.md` on 2026-12-06.*

Date: 2026-12-06 · Status: **canvas / plan — nothing built** (per brainstorming-and-planning skill).
Scope: the **items domain** — how API responses touch items in the app, what is applied, what can
be applied, and what to improve/revamp. This mirrors
[Part 2 — heroes API usage](#part-2-heroes-api-usage) for the Items tab.

**Skill pick** (per `skills/readme.md`, scanned fresh at task time): primary
`brainstorming-planning` (this is canvassing — diverge, converge, plan, `[DECIDE]`, confirm;
never auto-build), secondary `codebase-quality-review` (the evidence-first applied/unused audit
underneath). JSON contract rules from `skills/json` apply to any schema change below.

**Phase 1 (clarify) — restated, not re-asked:** Goal = maximize how the app uses item-related API
responses, in the applied / applicable / revamp frame. Who = MLBB Plus users (offline-first
bundled assets). Constraints = planning only, generated-asset pipeline rules (no hand-edited
sidecars), heroes group stays first in execution order — this canvas lines up behind it.

---

### 1. Executive answer

| | Summary |
|---|---|
| **Currently applied** | The app's items are **mostly not API data**: `catalog/items.json` (99 items, Fandom-wiki curated) + five sidecars (price/stats/description/matchup/buildpath) power Items list and Item Detail. The **only item API surface is two Academy equipment endpoints** (`/api/academy/equipment` + `/equipment/expanded`, 184/152 rows) → `academy/equipment.json` → (a) the EQUIPMENT DATA card on Item Detail, (b) the name-join that resolves hero-build item ids → catalogue items (drives Usage tab, "In builds" chip, Build WR sort). Measured item usage arrives **indirectly** through the hero builds/timeline endpoints. |
| **Can be applied** | The `targetequipid` upgrade graph (42 rows, dropped today), the id-reconciliation map (kills the fragile runtime name-join), passive `<font>` markup (45/152 rows), `equipicon` remote fallback, cross-source drift audit (equipment API vs curated sidecars), category cross-check (`equiptypename` vs catalogue chips), legacy-removed row labels, and a capture-gap probe for uncaptured item endpoints. |
| **Improvements / revamp** | One reproduced dead feature ("Upgrade of …" badge — root cause below), the two-id-spaces revamp (R1), matchup.json naming cleanup, `statsDetailed` value typing, equipment version stamping, and the fact the curated world has **no recurring producer** (one-shot `scripts/_migrate_split.py`) while the API world auto-refreshes — the two can drift silently. |

---

### 2. The two data worlds (audit base)

**World A — curated catalogue (NOT API-fed).** `catalog/items.json` (99 active items; `source:
https://mobile-legends.fandom.com/wiki/Equipment`; version `2.2.23-buildtree-2026-11-23`;
`patchChanges` + 7 `notes`) merged by id with `items/price.json`, `items/stats.json`,
`items/description.json`, `items/matchup.json`, `items/buildpath.json` (all 99 records) and
`items/portraits/<id>.webp`. Split from the old monolith by the one-shot `scripts/_migrate_split.py`;
**no recurring producer** refreshes it. Screens: `ItemsScreen` (search, "In builds • n" chip,
category chips, sorts incl. Build WR) and `ItemDetailScreen` (Overview / Build Path / Usage /
Hero Links), plus Patch screen `itemChanges[]` and `equipmentPatchChanges`.

**World B — Rone Academy equipment API (2 endpoints, the only item-ish API in the study set).**

| Endpoint | Rows | Payload | Producer → asset | Applied? |
|---|---|---|---|---|
| `GET /api/academy/equipment` | 184 | `equipid`, `equipname`, `equipicon` | `build_academy_assets.py --stage equipment` → `academy/equipment.json` (184 rows: `id, name, type, typeName, buildsFromId, stats, passives`) | ✅ mostly (icon dropped) |
| `GET /api/academy/equipment/expanded` | 152 | + `equipskill1..7`, `equipskilldesc`, `equiptips`, `equiptype`/`equiptypename`, `targetequipid` | merged over plain (expanded wins) | 🔶 mostly, `targetequipid` mis-mapped (R0) |

Join rule (the app's most load-bearing item invariant, from `Models.kt`): Academy equipment ids and
catalogue item ids are **different id spaces that collide numerically** (Academy `1001` = Dagger,
catalogue `1001` = Blade of Despair; Academy `2008` = Corrosion Scythe, catalogue `2008` = Ice
Queen Wand). They resolve **only** via `normalizeAcademyName` name-join (case/punctuation/'s/"the"
folding), never by id.

**Measured item usage** (Usage tab, "Built in n builds • % WR", Build WR sort, `HeroBuildTile`s)
comes from the hero builds/timeline endpoints via `heroes/academy.json`, not from item endpoints.

---

### 3. Currently applied — with measured coverage

Verified against the bundled assets (numbers reproducible from the files):

- **Name-join coverage: 89/184** equipment rows join the 99-item catalogue. The 95 misses are
  legacy rows (`"Greedy Crusher (removed)"`, `"百战神斧（已废弃）"`), blessing/boot chains
  ("Roaming Boots - Favor"), jungle tiers ("Hunter's Knife"), and renamed items.
- **Build resolution: 52 distinct** Academy equipids appear across the 133 heroes' measured builds;
  **52/52** are in the equipment table, **50/52** reach a catalogue item. The two misses are
  exactly the interesting ones: `3205 "Athena's Shield"` (catalogue renamed it **Valkyrie's Shield
  3015** — documented in `catalog/items.json` `patchChanges`) and `10001 "Lantern of Hope"` (not in
  the 99-item catalogue). Both render as unknown-item chips today.
- **EQUIPMENT DATA card** (Item Detail, "when the catalogue row is thin"): type/typeName,
  stat tips (`equiptips` split on `<br>`), passives (`equipskill1..7`, empty `"\n: "` slots
  dropped; `equipskilldesc` correctly not double-written).
- **Dormant / dead:** `equipicon` (never stored by the producer); `targetequipid` (see R0);
  `buildsFromId` is **0 on all 184 rows**.

---

### R0 · Reproduced dead feature — the "Upgrade of …" badge

`ItemDetailScreen.kt:309` renders `Upgrade of <name>` from `academyEntry.buildsFromId` —
**it can never show**: the bundled table has `buildsFromId != 0` on **0 of 184** rows. Reproduced
root cause in `project_equipment`:

1. `targetequipid` is a **semicolon-delimited upgrade-target list** ("builds into"), not a single
   source id — e.g. Ares Belt `2201` → `"3202;3203;3207;3212;2212;3208;3201;2208"`, cross-checked
   against the curated `buildpath.json` `buildsInto[]` (same direction). The producer stores it as a
   scalar **`buildsFromId`** — semantically inverted.
2. `int(target) if target.isdigit()` rejects every observed value (they all carry `;`, even
   single ones like `"3206;"`) → `0` unconditionally.

Fix shape (goes into the plan below): parse the list → `buildsIntoAcademyIds: [Int]`, and derive
the "Upgrade of …" line from the **curated** `buildPathIds` (or a reverse index of the API lists);
show "Upgrades into …" chips from the API list. Both directions then work and cross-check each other.

---

### 4. Diverge — 8 ideas (Phase 2)

**Idea 1 — Upgrade graph repair.** Parse `targetequipid` lists into `buildsIntoAcademyIds`, render
"Upgrades into" chips + "Upgrade of" from the reverse edge.
- Pros: resurrects dead UI (R0); the 42-row graph cross-validates the curated build tree. /
  Cons: needs `schemaVersion`-aware loader tolerance. — **Best for:** immediate, evidenced wins.

**Idea 2 — Id-reconciliation map.** Producer writes `catalogId` onto each equipment row (name-join
+ a small override table for renames like Athena's Shield → Valkyrie's Shield 3015).
- Pros: kills runtime join fragility; fixes 3205/10001-type misses deterministically; the loader
  keeps its "never join by numeric id" rule. / Cons: override table is hand-maintained. —
  **Best for:** reliability of every build/usage surface.

**Idea 3 — Passive `<font>` rendering.** 45/152 expanded rows carry `<font color=…>` markup (and
`equiptips` has `<br>`); same markup exists in every hero `skilldesc`.
- Pros: one shared annotated-text component serves skills + equipment; visible polish. /
  Cons: parser must ignore unknown tags (`api-networking`: ignore unknown keys). — **Best for:** UI lift.

**Idea 4 — Fallback text for thin rows.** Use `equipskilldesc`/`equiptips` as description fallback
when `items/description.json` is thin; show stats from the API when `statsDetailed` lacks the row.
- Pros: fills real gaps with data we already bundle. / Cons: duplicate-source precedence needs a
  rule (curated wins, API fills). — **Best for:** catalogue coverage holes.

**Idea 5 — Cross-source drift audit.** `--stage audit` for items: equipment API stats/passives vs
curated `stats.json`/`description.json`; API upgrade edges vs `buildpath.json` edges; category
chips vs `equiptypename`; report-only like the hero roster audit.
- Pros: catches patch drift between the two worlds; zero UI cost. / Cons: noise tuning. —
  **Best for:** keeping both worlds honest across patches.

**Idea 6 — Legacy-row labelling.** The 95 non-joined rows include "(removed)"/"（已废弃）" items;
hero builds referencing them could render "vaulted item" chips instead of unknown chips.
- Pros: honest history in Usage/Builds views. / Cons: niche audience. — **Best for:** trust polish.

**Idea 7 — Icon fallback chain.** Keep `equipicon` (remote wsrv.nl art) for equipment rows the
catalogue has no portrait for (e.g. Lantern of Hope).
- Pros: fewer blank tiles. / Cons: remote art = licence note + offline policy question. —
  **Best for:** only after a licence note lands (same caveat as heroes' art idea).

**Idea 8 — Capture-gap probe + version stamp.** Verify against the API docs whether item endpoints
beyond the two equipment collections exist (per-item detail, item popularity/win rates, patch
equipment changes); add any to the study crawl. Separately, stamp `equipment.json` with
`gameVersion` from `meta/version.json` (reference.json already does this).
- Pros: closes the "what don't we even capture" question; cheap. / Cons: probe may come back
  empty. — **Best for:** due diligence before bigger bets.

Not generated as ideas (rejected early): scraping more Fandom data (out of scope — the ask is API
usage), merging the two id spaces wholesale (too disruptive — see R1), item-only meta tiers (no
item-rate endpoint captured to base them on).

---

### 5. Converge (Phase 3) — top 3 and tradeoffs

| Option | Effort | Complexity for user | Maintenance | Best if… |
|---|---|---|---|---|
| **T1 = Idea 1 + 2** (upgrade graph + id map) | Medium (producer + small UI) | Low (more chips, fewer unknown tiles) | Low (map generated, overrides tiny) | you want dead UI fixed and joins deterministic before anything else |
| **T2 = Idea 5 + 8** (drift audit + capture probe) | Low | None (report-only) | Low | you want the two worlds to survive patch cycles without silent drift |
| **T3 = Idea 3 + 4** (markup + fallback text) | Medium (UI-heavy) | Low (nicer skill/item text) | Low | you want visible polish fast, shared with the heroes skills work |

**My pick: T1 first, T3 second, T2 alongside as a cheap safety net.** T1 is the items-side twin of
the heroes R1 repair (same pattern: produced-but-dormant feature, reproduced root cause,
producer-only fix that unlocks already-shipped UI), and Idea 2's `catalogId` makes every later
idea (usage badges, fallbacks, drift audit) trivial. T3 shares the `<font>` component with the
heroes skills roadmap. T2 costs almost nothing and protects both.

---

### 6. Plan skeleton for T1 (Phase 4 — build only on approval)

**1. One-sentence goal:** Item Detail shows working "Upgrades into / Upgrade of" relations and
every hero-build item chip resolves deterministically.

**2. User flow:** Item Detail → Overview → EQUIPMENT DATA card → "Upgrades into …" chips → tap →
that Item Detail ("Upgrade of …" line shows the reverse). Hero Detail → Builds tab → item chips
show correct icons/names for 52/52 referenced items (Athena's Shield resolves as Valkyrie's Shield).

**3. Screens/components:** `ItemDetailScreen` EQUIPMENT DATA card (chips + reverse line),
`AcademyComponents` shared `LinkedItemTile`, `HeroBuildTile` unknown-chip path shrinks.

**4. Data:** `project_equipment` parses `targetequipid` → `buildsIntoAcademyIds: [Int]`
(drop `buildsFromId`, or keep as derived reverse edge); producer name-join + override dict
`{"Athena's Shield": 3015, …}` writes `catalogId: Int?` per row; `validate_assets.py` gains
equipment checks (ids unique — already — plus `catalogId` resolution report).

**5. Edge cases:** legacy "(removed)" rows keep name-only chips; name-only plain rows (32) have no
graph edges — fine; `targetequipid` empty strings; override table misses stay unresolved (chip,
never a wrong join — the existing doctrine).

**6. What NOT to build (v1):** no id-space unification (R1 revamp stays separate), no new crawl
until Idea 8's probe answers, no remote icons (Idea 7), no `matchup.json` changes.

**7. Build order:** (1) producer `targetequipid` parse + `catalogId` join/overrides →
(2) `validate_assets.py` checks + producer tests on `test/api/academy/equipment*` fixtures →
(3) loader tolerance (old rows without new keys) → (4) UI chips + reverse line → (5) regen
`academy/equipment.json`, run the suite.

### 7. Improvements / revamp (queued behind the heroes ladder)

- **R1 — id-space unification (revamp).** One canonical item id + alias map in a
  `schemaVersion` bump; retires the three warning blocks in `Models.kt` and `catalogId`'s override
  table. The `json` skill's "one shape per thing" case.
- **R2 — `matchup.json` naming cleanup** (dual spellings `goodWith`/`synergiesHeroes`,
  `goodAgainst`/`worksAgainstHeroes`/`goodAgainstHeroes`…) — same treatment as heroes' seven
  relationship keys.
- **R3 — `statsDetailed` value typing** (`160` vs `"5%"` in one field) — normalize to
  `{stat, value: Number, unit: String}`.
- **R4 — curated-world refresh process.** `items/*` has no recurring producer (one-shot
  `_migrate_split.py`); document or script the wiki-refresh steps so 2.2.23 → next patch is not
  tribal knowledge; equipment.json already auto-refreshes — stamp both with the same game version
  (Idea 8).
- **R5 — provenance:** item data has no attribution line anywhere (catalogue is Fandom-sourced,
  equipment card is Rone-sourced) — one ProvenanceLine on Item Detail covering both sources.

### 8. Decisions

- [DECIDE: `catalogId` lives as a field on `academy/equipment.json` rows (recommended — one place
  per fact) vs a new `items/id-map.json` sidecar?]
- [DECIDE: rename overrides — a dict inside `build_academy_assets.py` (recommended, reviewed with
  the code) vs an editable sidecar file (breaks "generated, do not hand-edit")?]
- [DECIDE: "Upgrades into" chips list Academy names or resolved catalogue items (or both)?]
- [DECIDE: do un-catalogued items (Lantern of Hope) become greyed name-only chips in builds?]
- [DECIDE: execution order — items T1 before or after heroes R1? (heroes stays "first" per your
  earlier scope call; items T1 is independent and could ride along in the same producer pass.)]

---

**Phase 5 (confirm):** Does this canvas look right — is T1 (upgrade graph + id map) the right
first move for items, and does it queue behind or alongside heroes R1? If yes, I'll turn T1 into a
builder hand-off prompt; if not, tell me what to change — one thing at a time.

---

<a id="part-4-efficiency"></a>
## Part 4 — Efficiency canvas: app + dataset sourcing (grounded in `test/`)

*Added 2026-12-06 (same session). Skill pick (per `skills/readme.md`, scanned at task time): primary
`brainstorming-planning` (canvas mode), secondary `codebase-quality-review` (efficiency audit).
Evidence base: `test/api/**` captures (byte-level use-vs-transfer measurements over the 5 study
heroes), the bundled `app/src/main/assets/**` (redundancy measurements), `scripts/fetch_api_testdata.py`
+ `rone_client.py` + the three producers, and `Models.kt` / `AppViewModel.kt` load paths. Nothing
here is implemented.*

**Question:** how to make (a) the app and (b) the dataset sourcing scripts more efficient, with
`test/` as the reference.

**Method note:** every number below is reproducible from workspace files. "Used %" = share of
transferred bytes in fields the producers actually read. Unused ≠ waste when the data is on the
roadmap (Part 2's `min_win_rate*` buckets, Part 3's `targetequipid`) — waste means redundancy
(same bytes twice), never-planned fields, and repeated constants.

### 1. Executive answer

| | Summary |
|---|---|
| **Already efficient** | Producers project minimally (bundled assets carry no art URLs or CMS wrappers); trends 92% / roster 37% transfer utilization; throttled transport (0.2 s spacing, Retry-After, 503 failover, `code:0` validation, atomic writes); sidecars are the refresh unit; `relations` and `compatibility` already excluded from producer fetches; portraits are webp. |
| **Measurable wins** | Transfer is fat upstream: detail responses are **94% unused**, rank rows 7%, positions 11%. Bundled sidecars carry ≈ **160 KB removable** without losing information (legacyMatchup 42 KB, alias lists 16 KB, per-row constant strings 56 KB, duplicated rate fields 14 KB, 6-dp floats 32 KB). Startup parses **2,086 KB** eagerly, incl. a **double parse** of both catalogues (160 KB) for the `latest` flag and **guides 394 KB / 57 files** all at once. Sourcing: a full `update_assets` pass ≈ **1,200 calls / ≥4 min** throttle-bound, all unconditional. |
| **Revamp** | One schema-v2 pass (hoist constants, one shape per thing, merge duplicated rows — bundles heroes R8 + items R1); one-pass per-hero fetch shared across stages; skip-unchanged runs via fingerprints; offline replay from `test/` as the fixture source. |

### 2. Measurements (2026-12-06, from `test/` + bundled assets)

**A. API transfer utilization (used bytes ÷ transferred bytes):**

| Endpoint (per row/hero) | Used | Notes |
|---|---:|---|
| `/api/heroes/{id}` detail | **5–6%** | `skilldesc` HTML alone = 31%, art URLs 8%; `heroskin`/`tale`/`recommendmasterplan`/`skillvideo` empty-but-present; CMS wrappers |
| `/stats`, `/counters` | **10%** | used = `heroid`+`increase_win_rate` tables; the rich `min_win_rate*` buckets are Part 2 idea D (roadmap, not waste) |
| `/rank` row | **7%** | `sub_hero` pairing block = 1,332 B of the 1.7 KB row; 924 B art URLs/row (main + 5 sub heads) — Part 2 idea E |
| `/positions` row | **11%** | 12-key CMS wrappers per label (`_id`, `createdUser`, …), art icons, `relation` again |
| `/api/heroes` roster row | **37%** | `head`/`smallmap` URLs dominate; its `relation` block is `/{id}/relations` verbatim |
| `/{id}/relations` | **0% new** | byte-identical to the roster's `relation` (verified on 126 and 95) |
| `/{id}/trends` | 92% | nearly all used |
| `/{id}/skill-combos` | 24% | nested `skill_id[].data` carries full skill records for 3 ids |

**B. Full-roster projection (heroes group, 133 heroes):** 3 collections (883 KB) + 133 × 31.8 KB ≈
**5.0 MB, 801 calls, ≥2.7 min** at the documented 50 req/10 s. The Academy group adds ≈ 400 calls.
A full `update_assets` pass ≈ 1,200 calls ≈ **≥4 min** throttle floor — every call unconditional today.

**C. Bundled-asset redundancy (compact bytes; all reversible removals):**

| Item | Size | Where |
|---|---:|---|
| `legacyMatchup` blocks | 42.4 KB (15% of `synergies.json`) | kept "for one release" — see the [DECIDE] below |
| Alias list keys (`goodAgainst`/`badAgainst`/`goodWith`/`bestPartners`) | 16.2 KB (6%) | duplicates of `counters`/`counteredBy`/`synergies` (json skill: one shape per thing) |
| Per-row constant strings (`tierSource`, `tierSourceUrl`, `trendAttribution`, `matchupDataSource`, …) | ≈ 55.6 KB | identical string × 133 rows in `ranking.json` + `synergies.json` — hoistable to document level |
| Duplicated rate/tier fields (`rankings.heroes[]` vs snapshot `heroes[]`) | 14.5 KB | same win/pick/ban + tier twice in one file |
| Float precision 6 dp → 4 dp | ≈ 32 KB | `academy.json` 10.5%, `ranking.json` 4.3%, `synergies.json` 2.3% |
| **Total identified** | **≈ 160 KB** | ≈ 20% of the heroes sidecars, ≈ 7.5% of all bundled JSON |

**D. Startup parse weight** (`GameData.load`, all eager on `Dispatchers.IO` before first
composition): total **2,086 KB** — heroes sidecars 1,276 KB, guides **394 KB / 57 files**, items
151 KB + catalogue 50 KB, academy 101 KB, heroes catalogue 109 KB, patches 6.5 KB. Plus a
**double parse**: `heroesLatest`/`itemsLatest` re-read and re-parse both catalogues (160 KB) just
to extract `latest`. No thread-blocking issue — it is parse/open work done before first frame.

### 3. Sourcing-side ideas (diverge)

- **S1 One-pass per-hero fetch (`--stage all`).** A shared fetch layer pulls each hero's 5 endpoints
  once and feeds the detail/matchups/trends projections. Same call count, one retry/failover state,
  one run summary; halves the operator overhead of the three-run dance. Effort: low-medium.
- **S2 Skip-unchanged runs.** Fingerprint upstream (rank rows already hash into `ranking.json`
  `version`; records carry `_updatedAt`) → `--only-changed` skips heroes whose inputs did not move.
  Typical weekly run drops ≈ 1,200 calls to an estimated 200–400. Effort: medium. [DECIDE: fingerprint source]
- **S3 Parallelism within the rate budget.** 2–3 workers on a shared token bucket (5 req/s) hide
  per-request RTT; wall time approaches the throttle floor (2.7 min for the heroes group). Effort:
  low-medium (transport already spaces requests serially; make the throttle shared).
- **S4 Offline replay from `test/` as the fixture source.** Map routes to files per the "path is
  the route" rule (`test/api/heroes/126/stats.json` ↔ `/api/heroes/126/stats`) so tests and offline
  builds replay captures with zero network — today `CapturedSource` expects a different filename
  layout (`stats-122.json`), so `test/` cannot serve directly. Effort: low. The biggest direct
  payoff of "use `test/` as reference".
- **S5 Fetch-discipline rules (mostly already true).** Producers fetch neither `relations` (the
  roster carries it) nor `compatibility` (alias of `/stats`) — codify in tests so a future endpoint
  list cannot regress. The study crawl keeps `relations` deliberately: it *proved* the duplication.
  Effort: low.
- **S6 [VERIFY] field selection.** If the API supports `fields=`/sparse responses, detail could
  drop 10 KB → ≈ 1 KB per hero (≈ 1.2 MB off a full crawl). Unknown — one probe call settles it.

### 4. App-side ideas (diverge)

- **A1 Safe trims (no schema change).** Drop `legacyMatchup` (42 KB) + round published rates to
  4 dp (32 KB). Watch: `validate_assets` requires `patchTrend` == series delta — round the derived
  value consistently. Effort: low.
- **A2 Schema-v2 pass (one-shape-per-thing).** Hoist per-row constants to document level (56 KB),
  drop the four alias lists (16 KB), merge the duplicated ranking rows (14 KB). Bundle with heroes
  R8 + items R1 into one loader-tolerant version bump (≈ 90 KB, one migration instead of three).
  Effort: medium.
- **A3 Lazy per-role guides.** Home shows one role's guide panel, but `GuideLoader.loadAll` parses
  394 KB / 57 files up front; load the selected role first, the rest on demand (overlay briefings).
  Effort: medium. Only if cold-start profiling shows it matters — measure first.
- **A4 Kill the double parse.** Capture `latest` during the main catalogue pass instead of
  re-parsing both files (160 KB re-parse). Effort: trivial.
- **A5 Keep, don't "fix" (measured non-goals).** org.json at 2 MB scale, 224 px webp portraits,
  sidecar granularity (the refresh unit), install-time validation — all fine by measurement.
  Explicit non-goals: binary formats, parser swaps, image recompression.

### 5. Converge (top 3 + tradeoffs)

| Option | Effort | Risk | Payoff | Best if… |
|---|---|---|---|---|
| **T1 = A1 + A4** (safe trims + double-parse fix) | Low | Very low (produced files, tests cover) | −74 KB shipped, −160 KB parse, consistent precision | you want wins in the next regen with zero migration |
| **T2 = S2 + S3 + S4** (skip-unchanged + shared throttle + `test/`-replay) | Medium | Low | sourcing wall time 5–8 min → ≈ 1–2 min typical; CI builds go offline | the weekly `update_assets` run feels slow or rate-limit-fragile |
| **T3 = A2** (schema v2 with heroes R8 + items R1) | Medium | Medium (loader + 3 domains) | −90 KB, one shape per thing, one migration | you are ready to do the version bump anyway |

**Pick: T1 first (next asset regen), T2 next sourcing run, T3 as the single consolidated schema
pass.** T1 and T3 touch the same producers — if the bump is imminent, fold T1's precision policy
into T3's migration instead of doing it twice.

### 6. Plan skeleton — T1 (build only on approval)

1. **Goal:** ≈ 20% lighter heroes sidecars and 160 KB less startup parse, with no schema change.
2. **Changes:** `build_hero_enrichment.py --stage matchups` stops writing `legacyMatchup`; the three
   producers round published fractions to 4 dp (derived `patchTrend` computed against the rounded
   series, so the validator's consistency check passes); `Models.kt` `GameData.load` reads `latest`
   from the already-parsed document.
3. **Tests:** `test_validate_assets.py` patchTrend-consistency case with a rounded series; producer
   tests replay `test/api/**` fixtures (via the S4 adapter if it has landed, else `CapturedSource`).
4. **Regen + validate:** rebuild `ranking.json`, `synergies.json`, `academy.json`; run
   `validate_assets.py`.
5. **Out of scope for T1:** schema v2, lazy guides, parallel fetch, field selection.

### 7. Decisions

- [DECIDE: rounding policy — 4 dp (0.01 pp) vs 5 dp; and does `patchTrend` round before or after
  the delta? (the validator must agree either way)]
- [DECIDE: `legacyMatchup` removal now, or hold one more release as originally promised? (same
  "one release" question as heroes R8 and items R1)]
- [DECIDE: T2 fingerprint source — rank-block `version` hash vs per-record `_updatedAt` vs content
  hash of `test/`-style captures]
- [DECIDE: T3 scope — one schema-v2 change bundling heroes R8 + items R1 + hoisting, or three
  smaller bumps?]
- [DECIDE: A3 lazy guides — measure first (add a startup trace) or go straight to per-role
  loading?]

**Phase 5 (confirm):** does this efficiency canvas look right — T1 at the next asset regen, T2 for
the next sourcing run, T3 as the one consolidated schema pass? Anything to reorder?

---

## Part 5 — Implementation record (2026-12-06): what landed and how each `[DECIDE]` resolved

Applied on the owner's instruction ("do the canvas and apply recommended refactoring for it all"),
scope = refactoring only (repairs/restructures); net-new UI features stayed deferred. Everything
below ran green: `python3 -m unittest discover -s scripts -p "test_*.py"` (228 tests) and
`python3 scripts/validate_assets.py` (all checks, 1 pre-existing warning).

### Landed

**Heroes (Part 2)** — `scripts/build_hero_enrichment.py`:
- **R1:** `_skill_levels` is lenient (`"2/1"` → `[2, 1]`; `0`/junk dropped); skill matching is
  positional off the sidecar `type` labels; `SKILL_SLOT_BY_SUFFIX` is an ordering hint applied
  only when every suffix maps (fixes 95/126/133-style kits and the 9550/12670/13380 exceptions).
- **R7:** per-hero try/except in all three write stages — a bad hero warns and is skipped, the
  stage aborts only when every hero fails (the pre-canvas pipeline died on hero 23's `'0'` level).
- **R8:** synergies rows are the measured trio only ({`id`, `counters`, `counteredBy`, `synergies`,
  `winRateDelta`, `countersReason`}); `goodAgainst`/`badAgainst`/`goodWith`/`bestPartners` and the
  `legacyMatchup` block are gone from storage and synthesised at load (Models.kt fallbacks).
  Provenance hoisted to document-level `matchupMeta`; `matchupDataSourceUrl` is a `{id}` template.
  Ranking rows shed `trendUpdated`/`trendWindow`/`trendAttribution`/`tierSource`/`tierSourceUrl`/
  `tierUpdated` → `trendMeta`/`snapshotMeta` blocks (snapshotMeta hoisted from the first row that
  carried the keys).
- **T1:** `--stage all` runs detail→matchups→trends from one `--input-dir`/`--fetch` source.
- **T2:** `CapturedSource` accepts both the flat capture layout and the `test/` route layout
  (`heroes/<id>.json`, `heroes/<id>/{stats,counters,trends,skill-combos}.json`,
  `heroes/{roster,positions}.json`); S4 — `test/` is the fixture source.

**Items (Part 3)** — `scripts/build_academy_assets.py`, `validate_assets.py`, `Models.kt`,
`ItemDetailScreen.kt`:
- **R0/T1:** `targetequipid` is a semicolon-delimited builds-**INTO** list (verified against the
  curated trees: Roaming Boots - Favor targets 3513…3573). Rows carry `buildsIntoIds` (published
  targets), `buildsFromIds` (derived reverse edges) and `buildsFromId` (first derived component,
  0 = none) — the badge can render for the first time. `catalogId` is a row field joining to
  `catalog/items.json` through `normalize_academy_name` (Kotlin port kept in sync) plus the
  verified `EQUIPMENT_CATALOG_OVERRIDES` dict (`"athenashield" → 3015`; the normalized key drops
  the possessive, so it is one `s`). Unresolved stays 0 ("Lantern of Hope" — 87/99 names join).
- **T2:** `validate_assets.py` checks `buildsIntoIds`/`buildsFromIds` shape, no self-links or
  duplicates, reverse-edge consistency (`buildsFromId == buildsFromIds[0]`) and `catalogId ∈ items`.
- **T3:** `Models.kt` gains `buildsIntoIds`/`buildsFromIds`/`catalogId` fields
  (additive; old generators still load), and the Item Detail "Upgrade of …" badge lists every
  component name from `buildsFromIds` (falls back to the scalar for old files).

**Efficiency (Part 4)** — schema v2 is one consolidated bump (see resolved T3 scope):
- **T1 (4-dp rounding):** level rates/deltas publish at `RATE_DECIMALS = 4` (0.01 pp) across
  skills/synergies/ranking/academy; trend-series points and the derived `patchTrend` use
  `TREND_RATE_DECIMALS = 5` so micro-trends survive differencing (4 dp zeroed them) while
  `validate_assets`' "patchTrend == last − first" check stays exact.
- **T2 (S4 fixture source):** both producers rebuild offline from `test/`; bundled assets
  regenerated from it in this change (5 study heroes enriched, the rest untouched).
- **T3 (schema v2):** the one bump bundling heroes R8 + items T1 + provenance hoisting + rounding.
  Measured effect on the bundled files: `synergies.json` 289 → 92 KB, `ranking.json` 245 → 199 KB,
  `heroes/academy.json` 408 → 386 KB; `equipment.json` grew 89 → 112 KB because the upgrade graph
  and catalogue join are finally stored; `skills.json` +7 KB (combos/skillOrder now populated for
  the captured heroes — closing the 2026-12-05 "detail stage failed" gap).
- **T2 (Kotlin):** `GameData.load` no longer re-parses the catalogs for `heroesLatest`/
  `itemsLatest` (the flags ride out of `mergedRecords`' first parse); `mergedRecords` copies
  `*Meta` block keys onto rows as defaults (row keys win, `{id}` templates resolve per row), so
  every row-level provenance read keeps working against v2 files.

### Decisions resolved

| `[DECIDE]` | Resolution |
|---|---|
| §3 goal (Part 1) | Build-ready contracts — the study fed these implementations directly |
| `study_test_api.py` (Part 1) | One-off commands only; no new script |
| R1 slot fix (Part 2) | Positional match off sidecar `type` (recommended); suffix map is an ordering hint |
| 133-style kits (Part 2) | Skip until counts match (count guard) — hero 133 warns and keeps its curated skills |
| Anti-synergy group (Part 2) | **Deferred** — net-new UI, out of the refactoring scope |
| R2 scope matrix days×rank (Part 2) | **Deferred** — new feature |
| R8 `legacyMatchup` retention (Part 2/Part 4) | **Removed now** — loader never read it; "hold one release" bought nothing for 42 KB |
| `catalogId` location (Part 3) | Field on `academy/equipment.json` rows (recommended) |
| Rename overrides (Part 3) | Dict inside `build_academy_assets.py` (recommended), normalized keys, verified ids |
| "Upgrades into" chips / greyed un-catalogued chips (Part 3) | **Deferred** — net-new UI |
| Execution order (Part 3) | Moot — landed in one pass, heroes and items together |
| S2 fingerprint source (Part 4) | **Deferred** — sourcing optimization, not a restructuring |
| Rounding policy (Part 4) | 4 dp levels / 5 dp trend series; `patchTrend` derived from the rounded series (validator-exact) |
| T3 scope (Part 4) | One schema-v2 change bundling heroes R8 + items R1 + hoisting (recommended) |
| A3 lazy guides (Part 4) | **Deferred** — needs a startup measurement first |

### Deferred (explicitly out of this change)

Anti-synergy UI group, chart period toggles, font-markup rendering in Academy text, remote icon
fetching, capture probes, ranking-rows merge into the snapshot (~14.5 KB — it changes the rankings
block's public shape), S1 source fingerprinting, S3 drops of the `rankings` block, A3 lazy guide
loading. Kotlin was edited but not compiled here (no JVM in this environment): `Models.kt`,
`ItemDetailScreen.kt` changes are signature-safe (additive fields, fallback chains) and the pinned
Kotlin tests construct models with named arguments only.

---

## Part 5 addendum (2026-12-06, later) — the remaining doable refactorings landed

On the owner's follow-up ("do the refactoring of those that are doable"), the two remaining
items that qualify as pure refactorings landed:

- **A2 remainder — ranking-rows merge (14.5 KB).** `build_hero_rankings.py`'s
  `merge_ranking_document` now folds `rankings.heroes[]` into the tier-snapshot rows by id
  (rates + tier overwrite — the loader already displayed the block's values — and
  `score`/`adjustedScore`/`lowSample`/`compositeRank`/`winRateRank` join them). The published
  `rankings` block keeps its metadata only (`schemaVersion` 2). `Models.kt` parses the rank
  fields off the rows and applies just the block-level provenance; the old overlay path stays
  for pre-merge generations (downloaded or bundled), and `DatasetStore`'s install-time
  validation accepts either shape. The enrichment trends normalizer's row whitelist carries
  the five rank fields. The bundled `ranking.json` was migrated in place from its own block
  (value-preserving). "one shape per thing" is now complete for the ranking file.
- **S5 — fetch-discipline tests.** `scripts/test_fetch_discipline.py` pins the exact fetch
  surface of both `LiveSource`s and the rankings slice, and asserts no producer path ever
  contains `/relations` or `/compatibility` (the study crawl keeps `relations` deliberately —
  it proved the duplication).

### Verdicts on the rest (not refactoring, or not doable from this environment)

| Item | Verdict |
|---|---|
| S1 one-pass per-hero fetch | The headline (one invocation, one source, one summary) landed as `--stage all` in the main round; the remaining per-hero reordering changes no call count — deliberately skipped |
| S2 skip-unchanged runs (fingerprinting) | Doable, but it is a caching feature and needs the `[DECIDE: fingerprint source]` answered first (rank-block `version` hash vs `_updatedAt` vs content hash of captures) — say which and it can be built |
| S3 parallel fetch (shared token bucket) | Doable in principle, but its failure modes are network-side (503/429 pressure) and this environment cannot reach the API to validate it — pair it with the next real `update_assets` run |
| A3 lazy per-role guides | Its own decision was "measure first"; there is no JVM here to take the cold-start measurement |
| S6 `[VERIFY]` field selection | Needs one live probe call against the API — not possible from this sandbox |
