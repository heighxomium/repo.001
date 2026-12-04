---
name: skills-picker
description: Route any task to the correct skill in skills/. Use this first before doing a task, to pick and load the matching skills/<name>/skill.md. Auto-discovers new skills by scanning the folder, no manual catalog update needed.
---

# Skills Picker - Auto-Discovering Router

## Purpose

This file routes any task to the correct skill in `skills/`.

It does NOT contain a hardcoded catalog. The catalog is built fresh on every task by scanning the filesystem. Adding a new skill requires zero edits to this file.

## Core principle

Never trust memory, never trust a hardcoded list in this file, and never guess a skill path.

Source of truth is always the filesystem at task time:

```
skills/
  readme.md              <- this file, NOT a skill, ignore as a candidate
  <skill-name>/
    skill.md             <- the skill
  <another-skill>/
    skill.md
```

If a skill is not on disk, it does not exist. If a skill is on disk but not listed in an old version of this file, it still counts.

## Skill location convention

A skill is discoverable only if it follows this convention:

- Folder: `skills/<skill-name>/`
- File: `skills/<skill-name>/skill.md`
- Folder name: lowercase kebab-case, for example `cooking`, `codebase-quality-review`
- `skill.md` must start with frontmatter containing `name` and `description`, and contain a `When to use` or `Use when` section

Ignore when scanning:
- This file: `skills/readme.md`
- Hidden folders: starting with `.`
- Disabled folders: starting with `_`, for example `_archive`, `_templates`, `_drafts`
- Folders with no `skill.md` inside

Handle case variation: `skill.md` and `SKILL.md` are the same skill. Prefer `skill.md` if both exist.

## Auto-discovery protocol

Follow these steps in order, every time, even for simple tasks:

### Step 1: List skills

List all subfolders in `skills/`.

If the folder cannot be listed, stop and say: `Could not list skills/, proceeding without a skill.` Do not guess.

### Step 2: Read candidates lightly

For each subfolder found, read only its `skill.md` frontmatter and its `When to use` section. Do not load full skill files yet.

Extract for each candidate:
- `name` from frontmatter, fallback to folder name
- `description` from frontmatter, fallback to first heading or first paragraph
- Triggers from `When to use`, `Use when`, `Triggers`, or `Keywords` sections if present
- Path: `skills/<folder>/skill.md`

If a `skill.md` has no frontmatter or no `When to use`, still include it as a candidate, but mark it `low-confidence` and read its first 50 lines to infer intent.

Build a temporary catalog from what you just read. Discard it after the task. Do not save it back to this file.

### Step 3: Match the task

Parse the task first:
- What is the deliverable?
- What domain is it in?
- What action is requested: create, review, plan, fix, cook, write, analyze?

Score each candidate:

- Score 3 - Exact intent match: the skill description or `When to use` describes this exact task and deliverable.
- Score 2 - Strong domain match: the skill covers this domain and most of the task.
- Score 1 - Keyword only: one word overlaps but the deliverable is different.
- Score 0 - No match.

Pick the highest score.

Tie-breakers, in order:
1. Skill that covers the whole task beats a skill that covers only part of it.
2. More specific skill beats a more general skill.
3. Skill with an explicit example matching this task beats a skill with only keywords.

### Step 4: Load only the winner

Read the full file at the winner's Path. Do not act from the short description you read in Step 2.

Follow that `skill.md` exactly. If it conflicts with general behavior, the skill wins for that task.

Tell the user which skill you picked, in one line. Example: `Using skill: cooking (skills/cooking/skill.md)`

### Step 5: Multi-skill tasks

If a task clearly spans two skills:
- Pick one primary skill, the one for the main deliverable.
- Note the secondary skill in one line.
- Load the primary first, complete its workflow, then load the secondary if still needed.
- Do not load every loosely related skill.

If a task is ambiguous between two equally scored skills, ask one clarifying question OR pick the best fit and state your assumption in one line. Do not silently pick a weak match.

## Rules

- Always run auto-discovery before starting a task, even if you think you know the answer.
- Only pick paths you just discovered on disk. Never invent a skill path.
- Never do a task from memory when a discovered skill matches it.
- If a discovered `skill.md` is missing, malformed, or empty, skip it, note it in one line, and try the next best match. Do not guess its contents.
- If no skill scores 2 or higher, proceed without a skill and say in one line: `No matching skill found, proceeding without a skill.`
- Do not load two skills that contradict each other without telling the user which one you prioritized and why.
- Do not skip the picker because a task looks simple.

## Adding a new skill - No readme edit needed

To add a skill, only do this. Do not edit this file:

1. Create `skills/<new-skill-name>/skill.md`
2. Give it frontmatter:

```yaml
---
name: <new-skill-name>
description: <One sentence: what it does and when to use it>
---
```

3. Include a `When to use` section with triggers and one example prompt.
4. Done. The picker will find it on the next task automatically.

To remove a skill, delete its folder. To disable it temporarily, rename its folder to `_<skill-name>`. No readme edit needed for any of these.

## Examples - Illustrative only, not authoritative

These are examples of how discovery should work. Do not hardcode them as the catalog. Always scan first.

- User: `I want to cook something with chicken and rice tonight`
  - Discovery finds `skills/cooking/skill.md`
  - Description says cooking, recipes, meal planning
  - Score 3 -> Load `skills/cooking/skill.md`

- User: `Review this Kotlin + Python + JSON change before I merge it`
  - Discovery finds `skills/codebase-quality-review/skill.md`
  - Description says review Kotlin, Python, JSON assets for quality and future-proofing
  - Score 3 -> Load `skills/codebase-quality-review/skill.md`

- User: `Write a brand new skill for X`
  - Discovery may find no match for creating a skill
  - Proceed without a skill, unless a skill for authoring skills exists on disk

## Fallback and errors

- No `skills/` folder found: say so and proceed without a skill.
- No candidate scores 2 or higher: say `No matching skill found, proceeding without a skill.`
- Winner file cannot be read: say which skill failed, try the next best candidate.
- Catalog is empty after filtering ignored folders: proceed without a skill.

## Maintenance

Do not edit this file to add, remove, rename, or disable a skill. Edit only to change the routing logic itself, for example the scoring or tie-breakers.

If a new skill is not being picked, the fix is in that skill's `skill.md`, not in this file. Fix its frontmatter `description` and its `When to use` section to be more specific.
