# Temporary documentation

Short-lived documents are placed here: dated review notes, audit/check reports,
refactoring write-ups, and other working documents that are not part of the
permanent documentation set.

| File | Contents |
|---|---|
| `canvas-12022026.md` | Design canvas for the hero meta refresh and the manual data update (rev. 3 — implemented; the in-app manual update is still open). |
| `review-2026-12-03.md` | Review of that canvas, the verified Rone Arena contract, and the recommended tier calculation. |
| `launch-crash-review-2026-12-04.md` | Static review of the launch and overlay-start paths for crashes that stop the app opening. No confirmed every-launch defect; ranked risks, data issues, and what device logs to collect. |
| `rebuild-canvas-2026-12-04.md` | Proposal for rebuilding the repository from the root: survey of the current tree, status of the crash review, inputs that must be kept, hazards, options, phased plan and open decisions. No implementation yet. |
| `behavior-spec-2026-12-04.md` | Expected app behaviour and UI/UX derived from the source and its unit tests, with evidence levels and anomalies not to copy. The reference for the rewrite. |

Anything meant to be kept current with the code belongs in [`../main/`](../main/).
