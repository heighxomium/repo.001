# Temporary documentation — history, plans, audits, options
| `dataset-task-split-canvas.md` | canvas (2026-12-06) | Separate update tasks for image datasets vs text/description datasets when updating from the API: the two families measured (≈2.5 MB media with no producer vs ≈2 MB JSON with three), split shapes A–F, recommendation (manifest + split commit + content-hash skip), and the image source/licence [DECIDE]. |

Everything under `temp/` is **dated or optional by design**: it records what happened, what was planned, what was audited, or what could be done. It may describe superseded states and is not kept in lock-step with the code. What the app is *now* lives in [`../main/`](../main/readme.md); when the two disagree, `main/` wins and the entry here is history.

| File | Kind | Contents |
|---|---|---|
| `worker-main-386-failure-canvas.md` | failure analysis (2026-12-06) | Worker (Main) #386 Kotlin compilation failure, schema-v2 install-validation risk, and proposed regression and verification plan. |
| `item-tree-skill-icons-usage-canvas.md` | canvas / plan (2026-12-06) | Evidence-first diagnosis and staged build plan for: Item Usage `LazyRow` duplicate-key crash (119 item/lane bands), skill icons absent because `build_image_assets.py` reads `data.id` instead of `data.hero_id` (plus the equipment-portrait ID-space landmine), and item build trees diverging from the live Academy graph on 35/71 recipes + outdated pseudo-items/categories/tier sort. Planning only — 6 `[DECIDE]`s open. |
| `history.md` | chronology | What changed and when (matchups, tiers, item catalogue, Home simplification, data defects fixed, Rone integration, hardening, docs rebuild), "worth noting" items, the open roadmap with status, older audits kept for reference |
| `hardening-options.md` | option research + runbooks | AndResGuard, Obfuscapk and its maintained alternatives (LSParanoid, DexCfgObfuscator, XopProtector), O-MVLL / dProtect, and "is this hard enough without a packer?" — nothing here is in the build |
| `hero-ranking-implementation-canvas.md` | working record | Hero-ranking data integration: the Python Rone importer/calculator, offline tests and the manual repository-update workflow |
| `hero-ranking-source-audit.md` | audit (2026-12-04) | Rone Arena service terms, hosts, limits and the chosen scope for the hero-ranking source |
| `rone-api-maximization-plan.md` | plan / record (2026-12-05) | Consume the Rone Heroes endpoints through the producer → asset → Kotlin chain (skills, combos, matchups, trends) |
| `ui-dataset-maximization-plan.md` | plan / record (2026-12-05) | Rendering every key the two Rone producers add on the Heroes and Items screens; known limits (chart window, seed coverage) |
| `academy-api-maximization-plan.md` | plan / record (2026-12-05) | Consume 10 of the 17 Rone Academy endpoints (spells, talents, roles, equipment, per-hero builds, win rate by match length); the `ranks` removal |
| `hero-item-settings-remediation-plan.md` | plan / record (2026-12-06) | Collapsible hero and settings cards, popular-build mapping and icons, and item recipe trees; implemented the same day — the record documents the two id-space root causes, the 184-row equipment rebuild, the tree data repair and the test matrix |
| `todo.md` | backlog + change record (2026-12-04) | Proposed feature backlog and the Android Release Build #148 change record |
| `canvas.12062026.md` | canvas collection (2026-12-06) | The session's canvases merged as Parts 1–4: `test/` study plan (ideas A–H, 9-step plan), Heroes API usage maximization (applied / applicable / revamp, R1–R8 ladder), Items API usage maximization (T1–T3 convergence, dead "Upgrade of" badge), Efficiency canvas (app + sourcing: 160 KB removable asset weight, ≈1,200-call budget, T1–T3). Former files `test-api-study-canvas.md`, `heroes-api-usage-maximization.md`, `items-api-usage-maximization.md` are redirect stubs |

Rules for this folder:

1. A file is added here when it has a date in it or describes something that is not in the app. It is never edited to "keep up" with the code — a new dated entry or a new file is added instead.
2. A fact that is still true and that a reader needs to use the app is lifted into `../main/` and linked from here; the dated wording stays.
3. The plans (`*-plan.md`, `*-canvas.md`) are kept because they record *why* endpoints were consumed or skipped; they are not a to-do list. The only live to-do list is §3 of `history.md`.
