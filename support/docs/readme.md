# MLBB Plus documentation

These pages live at `support/docs/` — beside the pipeline and the backend, because a docs page is a
claim about this repository and the non-app half of it is `support/`. Every reference in code,
tests and workflows names the full path (`support/docs/main/data.md`), so a comment in `app/`
can be followed from the repository root without guessing.

Two shelves, one rule: **`main/` describes the app as it is in this commit; what happened and what is planned lives in `temp/`.**

| Shelf | What it holds | Rule |
|---|---|---|
| [`main/`](main/readme.md) | Current product, screens, structure, data contract, pipeline, setup, hardening, icons, references | Must match the source. If code changes, these change in the same commit. No history, no roadmaps, no "added on" notes. |
| [`temp/`](temp/readme.md) | Exactly four retained records: history, backlog/plans, dated review/contract references, and index | Read as records. They may describe superseded states; preserved specifications describe intended contracts and dated records are not proof of the current deployment. A finished plan becomes a history entry and is deleted, so completed canvases are not kept as files. |

Start in [`main/readme.md`](main/readme.md).
