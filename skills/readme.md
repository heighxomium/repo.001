---
name: skills-picker
description: Routes a task to the best discovered skill in skills/ by inspecting the filesystem, matching intent, and loading only the skill or small set of skills needed.
---

# Skills Picker

## Purpose

Route each actionable user task to the most specific skill currently present on disk. Discovery is filesystem-based, so new skills do not require a manual catalog edit. The picker is a router, not a replacement for the selected skill: after choosing, read the full `SKILL.md` and follow its workflow.

## When to use

Run discovery for every new actionable task, including a command, a request to edit/review/plan, a follow-up referent such as “that one,” or a task spanning domains. Stay in the current skill for a direct `continue` that clearly belongs to the active workflow. Skip it for a greeting, a question solely about this picker, or when the user explicitly says “without a skill.”

## Discovery is the source of truth

Discover only from the current filesystem. A valid skill is:

- `skills/<name>/SKILL.md` (preferred), or a legacy `skill.md` in that folder;
- frontmatter with `name` and `description`;
- a `## When to use` or equivalent activation section;
- a folder name that is lowercase kebab-case and matches frontmatter `name`.

Accepted legacy flat files may be recognized only if the discovery implementation supports them; do not invent a path. Ignore this `skills/readme.md`, hidden directories, directories beginning with `_`, backups, temporary files, and symlinks that leave `skills/`. If both `SKILL.md` and `skill.md` exist, prefer `SKILL.md` and note the duplicate.

Read the directory once per task. For each candidate, read frontmatter and the activation section first. Load the full file only after it wins. If frontmatter or activation is missing, keep the candidate low-confidence and do not score it above a strong domain match. Never use an old remembered catalog.

## Task parsing

Before scoring, extract:

- **Deliverable:** code change, review, plan, docs, issue, asset, release, answer, or other output.
- **Domain:** Android/Kotlin/Compose, data/JSON, assets, docs, CI, Git, security, repository tree, or another domain.
- **Action:** explain, create, fix, refactor, migrate, test, review, release, scan, or plan.
- **Scope:** file, feature, folder, app, workflow, or whole repository.
- **Constraints:** fixed branch, allowlist, no secrets, exact-copy asset, offline behavior, no commit/PR, runner evidence, and any user-stated non-goal.
- **Referents:** resolve “again,” “those,” “same as before,” and “continue” from this thread’s task/skill memory.
- **Flags:** `/scan` arguments such as `--full`, `--plan-only`, `--sweeps-only`, and `--help`.

Do not score on one keyword. “Make the JSON docs deeper” is a skill-authoring/docs task, not automatically a data-modeling implementation task. “Make this in-depth” refers to the last file/task when the referent is clear.

## Explicit commands

Commands beat ordinary scoring:

- `/scan [scope] [--full|--plan-only|--sweeps-only|--help]` routes to `refactor-loop`.
- `/skill --scan ...` is the supported legacy alias and routes to `refactor-loop`.
- `/skill <name>` or “use `<name>` skill” routes to the discovered exact skill if it exists; otherwise say it was not found and use normal scoring.
- `/help` or “list skills” lists discovered names and one-line descriptions, then stops. Do not start work.
- “Create/generate/improve a skill for X” is a skill-authoring task. Do not route to X as though the user asked to implement X.

If flags conflict, apply the first explicit command/flag and state the conflict briefly. `--help` never edits. For `/scan`, use the refactor-loop command contract and do not quietly convert it to a one-file fix.

## Scoring

Score candidates against the parsed deliverable, domain, action, scope, and constraints:

- **5 — command:** an explicit command maps to the skill.
- **4 — explicit:** the user names the skill or exact folder.
- **3 — exact intent:** the skill’s purpose and activation describe the requested work and output.
- **2 — strong domain:** it covers most of the domain but not the exact deliverable.
- **1 — keyword only:** a word overlaps; do not choose this if a 2+ candidate exists.
- **0 — no match:** unrelated or outside the skill’s scope.

Apply a penalty when a low-confidence candidate lacks frontmatter/activation, or when its instructions conflict with a user/system constraint. Do not treat a stale or malformed skill as authoritative just because its name sounds right.

Tie-breakers:

1. Orchestrator for a loop/sweep beats a single-purpose skill.
2. Exact deliverable + domain beats domain-only.
3. Specific skill beats general workflow skill.
4. Clear activation example beats keyword overlap.
5. If still tied and the choice changes scope or risk, ask one focused question; otherwise pick the safer fit and state the assumption.

## Skill slots

Use at most:

- one primary content skill;
- one secondary content skill only when the task truly crosses two domains and the primary does not cover the second;
- an orchestrator such as `refactor-loop`, which may delegate inside its own workflow.

Do not load the entire catalog or every skill that mentions the same noun. Load the primary first, then the secondary only if needed. If skills conflict, the primary’s task-specific rule wins unless the secondary is a stricter safety/system constraint; state the resolution in one line.

## Loading and response

After selecting:

1. Read the full winner file; if it is large, read all of it in bounded chunks, not only the first screen.
2. Validate that its instructions fit the actual repository and current user constraints. If a path/tool/assumption is stale, record the conflict and follow the repository/system truth.
3. Tell the user in one compact line, for example:
   - `Using skill: data-modeling-and-json (skills/data-modeling-and-json/SKILL.md)`
   - `Using skill: jetpack-compose-ui + state-management as secondary`
   - `Using skill: refactor-loop (scope: navigation; plan-only)`
4. Follow the selected workflow. Do not explain scoring unless asked.

If the winner cannot be read, say so briefly and try the next best candidate. If no candidate scores 2+, say `No matching skill found, proceeding without a skill.` and use general safe repository behavior.

## Session memory

Keep only for this conversation:

- last selected skill/path;
- last deliverable and scope;
- last decision/clarification;
- current workflow phase when an orchestrator is active.

Resolve:

- **again:** reload the last selected skill and retry the last task unless the user gives a new scope;
- **same as before:** reuse the last skill/scope and incorporate only the new change;
- **continue:** remain in the active skill/workflow;
- **those/that one:** refer to the last unambiguous list/suggestion; ask one question if two referents are plausible.

Do not carry this memory across threads, do not re-ask answered questions, and do not treat a referent as a new discovery when its meaning is clear.

## Universal safety constraints

These apply even when a selected skill omits them:

- **Repository operations:** inspect `git status --short --branch` and exact paths; preserve user changes; never delete/move the repository root or `.git`.
- **Branch:** work only on the current authorized branch. Do not switch, rename, or push another branch because a skill uses a generic feature-branch example.
- **Network:** check the allowlist; prefer in-repo files, authorized GitHub content, fixtures, and runner logs. Never bypass a block or fabricate fetched content.
- **Runner:** local checks are feedback; do not claim CI/build/release passes without the relevant completed green runner check. Report skipped/unavailable separately.
- **Secrets/privacy:** never request or store credentials in chat; never put tokens, private URLs, PII, or raw private data in source, logs, artifacts, commits, PRs, or skill docs.
- **Assets:** exact-copy versus restyle must be clear before transforming supplied assets. Preserve pixels and provenance for exact-copy work.
- **Scope:** do not add unrelated cleanup, dependencies, migrations, commits, PRs, issues, or releases without authorization.

## Skill maintenance

A normal new skill needs only a new folder and valid `SKILL.md`; do not edit this picker to add it. Improve this picker only when routing/discovery logic changes. Improve a skill’s own description and activation when it is not selected correctly.

When changing a skill:

1. Use `skill-authoring-and-maintenance` as the primary skill.
2. Keep one responsibility and a clear non-example.
3. Add inputs, ordered workflow, decision rules, verification, recovery, and report fields.
4. Compare neighboring skills for overlap/contradiction.
5. Validate frontmatter, exact folder/name, paths/commands, stale references, secrets, and the full diff.

## Examples

- `Fix the JSON parser and keep old datasets readable` → `data-modeling-and-json`, possibly `testing` as secondary.
- `Make the Knowledge Base cards open the right pages` → `knowledge-base-navigation`, possibly `jetpack-compose-ui` or `state-management` only if the implementation crosses that boundary.
- `/scan navigation --plan-only` → `refactor-loop`; no edits or PR.
- `Improve every skill in skills/` → `skill-authoring-and-maintenance`; the target skills are artifacts to improve, not implementation-domain skills to load first.
- `Use an exact copy of this icon` → `image-asset-fidelity`; do not generate or restyle it.
- `Is the PR green?` → `runner-and-ci`; inspect the exact revision and terminal check state.
- `again` after a data task → reload the last data skill; do not re-score a new domain.
- `No skill, just answer` → skip discovery as requested.

## Picker checklist

- [ ] Current `skills/` was discovered once.
- [ ] Task deliverable/domain/action/scope/constraints/referents were parsed.
- [ ] Explicit command was handled before scoring.
- [ ] Winner was selected by intent, not a keyword or stale catalog.
- [ ] Full winner was loaded and repository conflicts were checked.
- [ ] No more than the necessary skill slots were loaded.
- [ ] User received a compact skill-selection line.
- [ ] Access, branch, secret, asset, scope, and runner constraints were respected.
