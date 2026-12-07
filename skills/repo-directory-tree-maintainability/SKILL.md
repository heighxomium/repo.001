---
name: repo-directory-tree-maintainability
description: Audits and improves repository layout, naming, ownership, and navigation without moving files casually or breaking imports, links, generated outputs, or platform-required paths.
---

# Repository Directory Tree Maintainability

## Purpose

Make the tree predictable for a new contributor or agent while preserving useful platform conventions and minimizing migration risk. This skill is about where files live and how their ownership is explained; it is not permission to rewrite code inside every file or reorganize the repository for aesthetics.

## When to use

- Use when the user asks to organize, audit, clean up, restructure, or document a repository tree.
- Use when deciding where a new file belongs, reducing confusing nesting, removing junk drawers, or repairing stale path references.
- Use when a move affects imports, package names, asset paths, Gradle/source sets, scripts, docs, CI allowlists, or generated-file ownership.

**Example prompt:** “Audit the repository tree and make it easier to find Android sources, datasets, scripts, docs, and skills without breaking paths.”

**Do not use when:** adding one file to an obvious existing location or changing code behavior without a meaningful placement/ownership decision.

## Operating context

Inspect the current tree before proposing a target tree. In this repository the following boundaries are intentional and must not be flattened:

- `app/src/main/java/com/mlbb/plus/` is the Android package tree; `app/src/main/res/` and `app/src/main/assets/` are platform/resource boundaries.
- `scripts/` contains Python producers, validators, synchronization tools, captured test data, and tests; generated asset outputs must stay traceable to their producer.
- `docs/main/` is current-build documentation; `docs/temp/` is history/plans/backlog and may describe superseded states.
- `skills/<name>/SKILL.md` is the discoverable skill convention; `skills/readme.md` is the picker/router guidance and is not a normal app source directory.
- `.github/workflows/`, Gradle files, wrapper files, and repository-root config have platform/tooling ownership. Do not move them merely to satisfy a generic root-file limit.

The current source/docs win over generic folder patterns. A move is successful only when code, tests, generators, docs, workflows, and references agree.

## Non-negotiable invariants

- Inspect and show the current tree before proposing a migration; never design from memory.
- One folder should have one understandable responsibility, but required platform folders are not junk drawers.
- A file lives near its primary owner; shared placement requires evidence of actual reuse, not anticipated reuse.
- Never create `misc`, `stuff`, `other`, `new`, `final`, `backup`, or `temp` as a permanent home for uncertainty.
- A move includes import/package/resource/link/reference updates and verification in the same migration or an explicitly staged plan.
- Do not delete, rename, or move the repository root or `.git`; do not delete user files to make the tree look clean.
- Do not put secrets, private data, build output, or generated files in a more visible location for convenience.

## Audit inputs and preflight

1. Run a bounded tree listing and `git status --short`; record untracked and pre-existing changes before touching paths.
2. Inspect root config, package/source sets, Gradle settings, workflow paths, docs maps, generators, and test discovery patterns.
3. Measure depth, file counts, duplicate concepts, root clutter, orphan files, empty folders, inconsistent names, and stale path references.
4. Ask whether the user wants a full move, a no-move navigation improvement, or only a placement recommendation. Offer the no-move option when risk is high.

## Audit workflow

### 1. Show the current tree

Start with the relevant depth, then expand only suspicious areas. For Android, distinguish required paths such as `app/src/main/java`, `res`, and `assets` from the package/features inside them. Include files that are easy to miss: dotfiles, workflow files, generated manifests, test fixtures, and symlinks.

Use a table with evidence:

| Path | Observation | Evidence/impact | Candidate action |
|---|---|---|---|
| `path/` | Mixed ownership | Consumers/generator/tests show two domains | Split or add ownership README |
| `path/file` | Orphan or misplaced | No references; similar files live elsewhere | Verify before moving/deleting |
| `path/` | Deep nesting | Depth and repeated category names | Flatten one level if imports/links permit |

Do not label a folder bad solely because it is deep when the platform requires the prefix. Evaluate the controllable portion of the path.

### 2. Identify ownership and grouping

For each file, answer in order:

1. Is it a required root/tooling/config file?
2. Is it runnable automation, application source, resource/asset, test, documentation, generated output, or reference data?
3. Which feature or producer owns it?
4. Is it used by one feature, two features, or three or more? Proximity is the default; shared placement needs evidence.
5. Does its current path appear in code, Gradle, a manifest, a script, a workflow, a test, a doc, or a release allowlist?

Prefer feature grouping for feature-owned source, but do not force a new hierarchy into a small or platform-constrained area. For this app, package names and Android source/resource conventions are stronger than generic `src/features` advice.

### 3. Propose a target tree

Show only the relevant target tree and annotate purpose:

```text
/
  app/
    src/main/java/com/mlbb/plus/   # Android Kotlin source, grouped by current feature/boundary
    src/main/res/                  # Android resources; keep platform names
    src/main/assets/               # Bundled datasets/media; owned by loaders/producers
  docs/
    main/                          # Current build truth
    temp/                          # History, plans, backlog
  scripts/                         # Producers, validators, sync tools, test fixtures/tests
  skills/<skill-name>/SKILL.md     # Discoverable agent skills
  .github/workflows/               # CI/release automation
```

Target-tree rules:

- Keep root understandable, but do not move required config just to satisfy an arbitrary item count.
- Use lowercase kebab-case for new directory names unless a platform/package convention requires another form. Match the surrounding convention when adding within an existing tree.
- Use singular names for a single bounded concept (`core`, `theme`) and plural names for collections (`scripts`, `assets`, `screens`) consistently within the local area.
- Create a folder when it owns a feature or at least a coherent group; do not make a one-file folder for cosmetic symmetry.
- Avoid nesting the same category twice (`features/auth/components/buttons/primary`) unless the domain genuinely requires it.
- Do not move a file from a stable path merely because a theoretical pattern is prettier. The benefit must exceed import/link/migration cost.

### 4. Choose the lowest-risk intervention

Use this order:

1. **No move:** add or improve a README/map/ownership comment and place the next file correctly.
2. **Small move:** move one coherent feature or generated family and update all references atomically.
3. **Staged migration:** add an adapter/compatibility path, move producers/consumers in batches, then remove the old path.
4. **Broad redesign:** plan separately with user approval, because package/resource/build/release risk is high.

A no-move result is valid and often preferable for an active branch with unknown consumers.

## Placement decision guide

| Question | Placement | Check before finalizing |
|---|---|---|
| Required build/CI/config? | Existing root/tooling boundary | Workflow and Gradle references |
| Android Kotlin source? | Current package/feature boundary under `app/src/main/java` | Package declaration, imports, R8/reflection, tests |
| Android resource? | Required `res/<type>` directory | Resource references, qualifiers, lint |
| Bundled dataset/media? | `app/src/main/assets` family owned by loader/producer | Manifest/validator/consumer and offline packaging |
| Producer/validator/tool? | `scripts/` with nearby tests/fixtures | Workflow invocation and generated outputs |
| Current-build documentation? | `docs/main/` | Main README navigation and source truth |
| History/plan/backlog? | `docs/temp/` | Mark superseded/current status |
| Agent skill? | `skills/<name>/SKILL.md` | Frontmatter, picker discovery, exact folder name |
| Test? | Existing source-set convention, mirroring ownership where practical | Gradle/Python discovery and fixtures |
| Shared code? | Existing shared/core boundary only after reuse is demonstrated | Import direction and ownership README |
| Generated file? | Producer-defined output path, never an unexplained scratch folder | Generator, validator, CI allowlist |

If two locations remain plausible, put the file next to its primary consumer and document the reason. Do not duplicate it to make discovery easier.

## Migration workflow

### Plan

Write a move table before changing anything:

| Old path | New path | Owner | References to update | Verification | Rollback |
|---|---|---|---|---|---|
| `old` | `new` | feature/producer | code/docs/CI/tests | exact commands/search | reverse move/revert |

Include scope in/out, package/resource implications, generated-file provenance, docs changes, and a list of paths intentionally not moved.

### Move in safe order

1. Freeze the current diff and record checksums for important assets/generated files.
2. Move the smallest leaf/file group first; do not combine a location move with unrelated behavior changes.
3. Update Kotlin packages/imports, resource references, asset paths, Python imports, workflow allowlists, Gradle/source-set references, and docs links in the same step.
4. Search for the old path, package, filename, and related symbols. Search both tracked text and relevant generated/test fixtures.
5. Run focused compilation/tests/validators, then repository-equivalent checks. For Android, include the relevant `:app` variant and for scripts include lint/tests/asset validation.
6. Review `git diff --stat`, rename detection, binary changes, untracked files, and `git diff --check`.
7. Commit one coherent move only when authorized. A move commit should not silently contain feature behavior changes.

### Generated and binary files

Find the producer before editing a generated output. If a generated path must move:

- update producer defaults and consumers together;
- update validators, fixtures, workflow allowlists, CDN/mirror rules, and docs;
- regenerate rather than hand-editing the output;
- compare representative content/checksums and validate packaging;
- keep a rollback path to the previous generation.

For exact-copy images/icons, use the asset-fidelity skill; a directory migration must not alter pixels as a side effect.

## Navigation aids

A maintainable tree needs signposts:

- Root README: top-level map and links to current setup/structure docs.
- Non-obvious folder README: purpose, ownership, what does not belong, entry point, generator/consumer, and related docs.
- `docs/main/structure.md`: source/data/workflow boundaries when a move changes them.
- Skill folders: valid frontmatter and activation guidance; do not maintain a manual catalog that can drift from the filesystem.

Folder README template:

```markdown
# path/to/folder

Purpose: One sentence.
Owns: The feature, file family, or producer output.
Does not own: The nearest confusing alternative.
Entry point/consumer: `path/to/file`.
Generated by: `path/to/producer` (or “hand-maintained”).
Verification: `exact command or test`.
Related docs: `path/to/doc`.
```

## Verification checklist

- [ ] Current and target trees are shown and the reason for each move is explicit.
- [ ] All imports/package names/resource/asset paths, scripts, tests, docs, and workflow allowlists are updated.
- [ ] Search finds no stale old path except intentional migration/history references.
- [ ] Build/test/lint/asset validation tasks relevant to the moved area pass; skipped/unavailable checks are reported.
- [ ] No generated/binary asset was changed accidentally; exact-copy checks pass where relevant.
- [ ] Root and `.git` were never moved/deleted; no secrets/private data were introduced.
- [ ] The diff is focused and rollback/reverse mapping is documented.
- [ ] README/maps explain the new ownership well enough for a new contributor to find it quickly.

## Failure modes and recovery

- **Unexpected references:** stop the migration, restore only the affected move, map the missing consumer, and update the plan.
- **Package/resource build failure:** use the compiler error to update package declarations/imports/resource qualifiers; do not add duplicate files as a shortcut.
- **Generated output mismatch:** revert hand edits, update the producer, regenerate, and rerun validators.
- **Docs/CI path drift:** update the canonical current doc/workflow and add a focused search check before proceeding.
- **Scope explosion:** return to the no-move or staged option; defer unrelated cleanup to another task.
- **Pre-existing diff conflict:** do not overwrite it; ask or choose a non-overlapping path and explain the limitation.

## Do not do

- Do not create `misc/`, `stuff/`, `other/`, `temp/`, `new/`, `final/`, or `backup/` as permanent homes.
- Do not have `components`, `widgets`, `views`, and `ui` all own the same kind of thing without documented boundaries.
- Do not nest by type repeatedly inside a feature until a simple file needs five category levels.
- Do not duplicate a source file in two folders or leave a symlink/alias with unclear ownership.
- Do not reorganize the entire repository to add one file.
- Do not move platform-required Android/resource/workflow paths to satisfy a generic language pattern.
- Do not use tree cleanup to hide secrets, private endpoints, build outputs, or failing generated data.

## Completion report

Return:

1. the audited current tree and problem table;
2. the target tree or the no-move alternative;
3. exact moves and references updated;
4. checks/searches/runner results and unrun limitations;
5. generated/asset/license impact;
6. rollback mapping and deferred work.

A tree is maintainable when ownership and verification are obvious—not when it merely has fewer folders.
