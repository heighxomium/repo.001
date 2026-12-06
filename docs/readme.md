# MLBB Plus documentation

Two shelves, one rule: **`main/` describes the app as it is in this commit; what happened and what is planned lives in `temp/`.**

| Shelf | What it holds | Rule |
|---|---|---|
| [`main/`](main/readme.md) | Current product, screens, structure, data contract, pipeline, setup, hardening, icons, references | Must match the source. If code changes, these change in the same commit. No history, no roadmaps, no "added on" notes. |
| [`temp/`](temp/readme.md) | The change history, the feature backlog, and the index | Read as records. They may describe superseded states; nothing here is authoritative for the current build. A finished plan becomes a history entry and is deleted, so completed canvases are not kept as files. |

Start in [`main/readme.md`](main/readme.md).
