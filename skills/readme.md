---
name: skills-picker
description: Route any task to the correct skill in skills/. Use this first before doing a task, to pick and load the matching skill. Auto-discovers new skills by scanning the folder, no manual catalog update needed.
---

# Skills Picker - Auto-Discovering Router

## Purpose

Route any task to the correct skill. This file contains no catalog. The catalog is built fresh on every task by scanning the filesystem.

Adding a skill requires zero edits to this file.

## Core principle

Never trust memory, never trust a hardcoded list, never guess a path.

Source of truth is always the filesystem at task time.

## Skill location convention

A skill is discoverable if it matches one of these:

- Folder: `skills/<skill-name>/SKILL.md` — preferred, your convention
- Folder: `skills/<skill-name>/skill.md` — accepted, same skill
- Flat: `skills/<skill-name>-SKILL.md` — accepted, legacy flat files
- Folder name: lowercase kebab-case, e.g. `android-ci`, `debugging-error-fixing`
- `SKILL.md` must start with frontmatter containing `name` and `description`, and contain a `When to use` / `Use when` section

Ignore when scanning:
- This file itself
- Hidden folders: starting with `.`
- Disabled folders: starting with `_`, e.g. `_archive`, `_drafts`
- Folders / files with no `SKILL.md` / `skill.md` inside

If both `SKILL.md` and `skill.md` exist, prefer `SKILL.md`.

If a skill is not on disk, it does not exist. If it is on disk but not in an old list, it still counts.

## Auto-discovery protocol

Follow in order, every time, even for simple tasks.

### Step 1: List skills

List all entries in `skills/`.

If folder cannot be listed, stop and say: `Could not list skills/, proceeding without a skill.` Do not guess.

### Step 2: Read candidates lightly

For each candidate, read only frontmatter + `When to use` section. Do not load full files yet.

Extract:
- `name` from frontmatter, fallback to folder / file name
- `description` from frontmatter, fallback to first heading
- Triggers from `When to use` / `Use when` / `Triggers` sections
- Path

If no frontmatter or no `When to use`, still include as `low-confidence`, read first 50 lines to infer intent.

Build a temporary catalog from what you just read. Discard after task. Do not save it back here.

### Step 3: Match the task

Parse task first:
- Deliverable: what will you hand back?
- Domain: Android / Python / JSON / GitHub / shell / docs / etc.
- Action: create / review / plan / fix / generate / explain?
- Referents: resolve `again`, `those`, `that one`, `generate those` to the last task / last suggestion, not to a new search.

Score each candidate:
- Score 4 - Explicit: user named the skill by name, e.g. `use json skill`, `for shell bash`. This beats all other scores.
- Score 3 - Exact intent: description or `When to use` describes this exact task + deliverable.
- Score 2 - Strong domain: covers this domain + most of task.
- Score 1 - Keyword only: one word overlaps, deliverable differs.
- Score 0 - No match.

Pick highest score.

Tie-breakers, in order:
1. Whole task beats part of task.
2. Specific beats general. `android-ci` beats `github-mastery` for CI.
3. Explicit example matching task beats keywords only.
4. If still tied, do not silently pick weak match. Pick best fit and state assumption in 1 line, or ask 1 question.

Special cases:
- `generate a skill for X` / `generate those` = skill-authoring task, not a task for skill X. Do not route to X. Proceed without a skill, or use a skill-authoring skill if one exists on disk.
- `again` = retry last skill / last task with same skill. Do not re-pick from scratch. Reload last winner.
- `compact`, `concise`, `less tokens` = load `compactness` as a style skill, on top of primary + secondary. Style does not count toward the 2 content-skill limit. Keep picker output to 1 line in that case.

### Step 4: Load only the winner

Read full file at winner's path. Do not act from short description in Step 2.

Follow that `SKILL.md` exactly. If it conflicts with general behavior, skill wins for that task.

Tell user which skill you picked, in 1 line. Example: `Using skill: json (skills/json/SKILL.md)` or with style: `Using skill: json + compactness (skills/json/SKILL.md)`

Do not list the whole catalog. Do not explain scoring unless asked.

### Step 5: Multi-skill tasks

For each task, you can load up to 3 slots:
- 1 primary content skill — for main deliverable
- 1 secondary content skill — supports primary, if task clearly spans 2 skills
- 1 style skill — `compactness`, only if user asked for compact / concise / less tokens. Style does not count toward content limit.

Load primary first, complete it, then load secondary if still needed. Apply style skill to all output.
- Max 2 content skills per task. Do not load every loosely related skill.

## Rules

- Always run discovery before starting, even if task looks simple.
- Only pick paths you just discovered. Never invent a path.
- Never do a task from memory when a discovered skill matches.
- If winner file is missing / malformed / empty, skip it, note in 1 line, try next best.
- If no skill scores 2 or higher, proceed without a skill and say in 1 line: `No matching skill found, proceeding without a skill.`
- Do not load 2 skills that contradict without saying which you prioritized and why.
- Do not ask a clarifying question if a Score 3+ match exists. Ask only on true tie.
- Do not re-ask a question user already answered in this thread.
- Keep picker output compact: 1 line for pick, 1 line for secondary / assumption. No preamble, no catalog dump.

## Adding a new skill - No picker edit needed

To add, only do this. Do not edit this file:

1. Create `skills/<new-skill-name>/SKILL.md`
2. Frontmatter:
```yaml
---
name: <new-skill-name>
description: <One sentence: what it does and when to use it>
---
```
3. Include a `When to use` section with triggers + 1 example prompt.
4. Done. Picker finds it next task.

To remove, delete folder / file. To disable temporarily, rename to `_<skill-name>`. No picker edit needed.

## Examples - Illustrative only, not authoritative

Always scan first. Do not hardcode these as catalog.

- User: `Fix this JSON error`
  - Discovery finds `skills/json/SKILL.md`, description says fix / validate JSON
  - Score 3 -> Load `skills/json/SKILL.md`

- User: `Set up CI for my Android app`
  - Discovery finds `skills/android-ci/SKILL.md` + `skills/github-mastery/SKILL.md`
  - `android-ci` is more specific -> Score 3, load `android-ci`. Note `github-mastery` as secondary if needed.

- User: `Review this PR, it touches Kotlin + JSON`
  - Discovery finds `skills/android-code-review/SKILL.md`
  - Score 3 -> Load `android-code-review`. Note `json` as secondary if JSON is main issue.

- User: `Generate a skill for shell bash`
  - This is skill-authoring, not a shell task. Do not load `shell-bash`. Proceed without a skill.

- User: `again`
  - Reload last winner, retry last task. Do not re-pick.

## Fallback and errors

- No `skills/` folder: say so, proceed without skill.
- No candidate scores 2+: `No matching skill found, proceeding without a skill.`
- Winner cannot be read: say which failed, try next best.
- Catalog empty after filtering: proceed without skill.

## Maintenance

Do not edit this file to add / remove / rename / disable a skill. Edit only to change routing logic itself, e.g. scoring or tie-breakers.

If a skill is not being picked, fix is in that skill's `SKILL.md`, not here. Fix its frontmatter `description` and its `When to use` section to be more specific.
