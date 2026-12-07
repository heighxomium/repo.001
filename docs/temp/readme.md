# Temporary documentation — history and backlog

Everything under `temp/` is **dated or optional by design**: it records what happened and what could be done. It may describe superseded states and is not kept in lock-step with the code. What the app is *now* lives in [`../main/`](../main/readme.md); when the two disagree, `main/` wins and the entry here is history.

| File | Kind | Contents |
|---|---|---|
| `history.md` | chronology | What changed and when, "worth noting" items, the open roadmap with status, and older audits kept for reference |
| `todo.md` | backlog + change record | Proposed feature backlog (Mobalytics-inspired companion) and the Android Release Build #148 change record |
| `12072026.canvas.md` | plan (2026-12-07), **live** | Change-detection pre-flight: measured that data freshness is bimodal (live stats change daily; hero skills/combos are 15–20 months stale), the 1,232-request-per-run budget, nine options, and a plan to cut the daily run by 32% without ever reporting "unchanged" when data moved. Open `[DECIDE]`s in §7 |
| `20261207-release-artifacts.canvas.md` | plan (2026-12-07), **live** | Release artifacts: measured that the private repo's metered artifact storage was failing `upload-artifact` and skipping publishing entirely; the fix (publish inside `build-release`, publish-always release with an APK-only `releases/latest/repo.001` mirror (APK + `release-notes.md`; the AAB stays on the release page)). One open `[DECIDE]` in §5 |
| `readme.md` | this index | — |

Rules for this folder:

1. A file is added here when it has a date in it or describes something that is not in the app. It is never edited to "keep up" with the code — a new dated entry or a new file is added instead.
2. A fact that is still true and that a reader needs to use the app is lifted into `../main/` and linked from here; the dated wording stays.
3. The only live to-do list is §3 of `history.md` plus the backlog in `todo.md`. A plan that finishes becomes a timeline entry, not a kept file.

## Why the plans and canvases are gone (2026-12-06)

The dated plans, audits and canvases that used to live here — the API-maximization plans, the
ranking implementation canvas and source audit, the `canvas.12062026` collection, and the
item-tree, dataset-split, worker-386, hardening-options and quality-sweep canvases — were removed
on the owner's instruction, leaving this folder to `history.md`, `todo.md` and this index.

Their substance was not lost; it moved to where a reader would actually look:

| Was in | Now in |
|---|---|
| Outcomes of every plan and canvas | §1 timeline entries in `history.md` |
| Open and deferred items (`[DECIDE]`s, anti-synergy UI, chart toggles, fingerprinting, parallel fetch, lazy guides) | §3 open items in `history.md` |
| Rone source audit (terms, hosts, limits, scope) | §4 in `history.md`; current terms in [`../main/links.md` §5](../main/links.md) and [`../main/pipeline.md`](../main/pipeline.md) |
| Hardening options research and the "no packer needed" answer | [`../main/hardening.md` §5](../main/hardening.md#5-resource-and-native-obfuscation--not-in-the-build) |
| Data contracts and schema-v2 details the canvases proposed | [`../main/data.md`](../main/data.md) (the authority now) |
| The feature backlog the plans fed | `todo.md` |

The files remain readable in git history: `git log --diff-filter=D -- docs/temp/` lists the
deletions, and `git show <commit>^:<path>` recovers any one of them.
