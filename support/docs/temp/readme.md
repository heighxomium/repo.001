# Temporary documentation — three retained records

Only the following three files belong in this directory. Merge new history, plans, contracts and audit evidence into the appropriate retained record rather than adding another temporary document.

| File | Responsibility |
|---|---|
| [`history.md`](history.md) | Chronology, historical engineering records and decisions; original open roadmap |
| [`todo.md`](todo.md) | Open work only: release gates, device verification still owed, and the proposed feature backlog; completed items are pruned (recoverable from git) |
| `readme.md` | This index and consolidation map |

Current product behavior and operational setup are documented in [`../main/`](../main/readme.md). Historical/proposed statements in these three records do not override current source or prove deployment. The preserved normative test-phase contract defines intended cross-component agreement, not proof that the implementation satisfies every requirement.

## Consolidation map — 2026-12-12, extended 2026-12-15

The complete bodies of the former documents are retained under explicit anchors, with headings nested and references redirected. No deployment, signing, publication, historical finding resolution, or live verification is implied by this consolidation.

| Former document | Retained location |
|---|---|
| `ARCHITECTURE.md` | [history.md — consolidated record](history.md#archive-architecture) |
| `DATA_ARCHITECTURE.md` | [history.md — consolidated record](history.md#archive-data-architecture) |
| `ENGINEERING_AUDIT.md` | [history.md — consolidated record](history.md#archive-engineering-audit) |
| `IMPLEMENTATION_PLAN.md` | [history.md — consolidated record](history.md#archive-implementation-plan) |
| `REPOSITORY_ASSESSMENT.md` | [history.md — consolidated record](history.md#archive-repository-assessment) |
| `REPOSITORY_STRUCTURE.md` | [history.md — consolidated record](history.md#archive-repository-structure) |
| `TECHNICAL_DECISIONS.md` | [history.md — consolidated record](history.md#archive-technical-decisions) |
| `private-dataset-contract.md` | [history.md — consolidated record](history.md#archive-private-dataset-contract) |
| `release-publisher-pin-audit.md` | [history.md — consolidated record](history.md#archive-release-publisher-pin-audit) |

The 2026-12-12 review register (`temp.rep.1212.md`) was retired on 2026-12-15. Its seven open
findings and decisions are the first section of [`todo.md`](todo.md); its two normative records moved
to the archive in [`history.md`](history.md); everything it had already recorded as resolved stays
recorded by commit in `history.md`'s timeline, and the file itself is deleted rather than copied.
The two archive rows above were repointed from it.

On 2026-12-16, at the owner's request, `todo.md` was pruned to open work only: the consolidated
records of `private-dataset-delivery-plan.md`, `private-dataset-implementation-spec.md` and
`repo-runner-build-implementation.md` (the first two describing the now-implemented private
delivery system, the third an unapproved blueprint), the implemented UX canvas, and the historical
change record were removed. They remain recoverable from git history (see rule 4); their rows above
were deleted so no archive link dangles.

## Reading and maintenance rules

1. Keep this folder at exactly these three Markdown files. Add a dated section and update this index for future material.
2. Preserve original review provenance and status. A plan is not an implementation record; a mock or local test is not a device/production result.
3. Original file/line citations refer to pre-consolidation source documents and historical revisions, not line numbers in the expanded retained files.
4. Deleted document originals can be recovered from Git. Before consolidation they were present at commit `7b9d6b577351ce9ec7b3d7806d3cebb443602339`; for example: `git show 7b9d6b5:support/docs/temp/private-dataset-contract.md`.
5. The earlier 2026-12-06 canvas cleanup remains recorded in `history.md`; this consolidation supersedes the old temporary-folder inventory.
6. Keep operational references in `support/docs/main` synchronized with source; do not copy old runner YAML into an active workflow without the outstanding security and approval gates.
