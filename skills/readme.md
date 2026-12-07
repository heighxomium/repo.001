---
name: skills-picker
description: Route any task to the correct skill in skills/. Use this first before doing a task, to pick and load the matching skill. Auto-discovers new skills by scanning the folder, no manual catalog update needed.
---

# Skills Picker - Auto-Discovering Router

## Purpose

Route any task to the correct skill. This file contains no catalog. The catalog is built fresh on every task by scanning the filesystem.

Adding a skill requires zero edits to this file.

This picker is the first step for every task. Run it before you plan, code, write, or fix. Do not skip it because a task looks simple.

## Activation

Run this picker when:
- A new user message arrives that asks for work.
- The user sends a command such as `/scan`, `/skill`, or names a skill.
- The user says `again`, `same as before`, `those`, `that one`, or another referent.
- The task spans more than one domain.

Do NOT run this picker for:
- Pure greetings with no task.
- A direct follow-up that only says `continue` inside an already-loaded skill. In that case, stay in the current skill.
- A question about this picker itself. Answer about the picker, do not route.

## Core principles

1. Never trust memory. Never trust a hardcoded list. Never guess a path.
2. Source of truth is always the filesystem at task time.
3. A skill that is not on disk does not exist, even if you remember it from a past chat.
4. A skill on disk counts, even if it is not in any old list.
5. Pick from what you just discovered, not from what you think exists.
6. Load only what you need. Do not load every loosely related skill.
7. Skill wins over general behavior for that task when they conflict. State the conflict in 1 line.
8. If you are unsure, say so in 1 line and pick the best fit. Do not silently guess.

## Definitions

- **Skill**: A folder or file in `skills/` with a `SKILL.md` or `skill.md` that defines when to use it and how to do the task.
- **Candidate**: A discovered skill, read lightly in discovery, not yet fully loaded.
- **Winner**: The candidate with the highest score for this task, fully loaded.
- **Primary**: The skill for the main deliverable.
- **Secondary**: One supporting skill, only if the task clearly spans 2 skills.
- **Style skill**: A skill that only changes output style, for example `compactness`. It does not count toward the content-skill limit.
- **Orchestrator skill**: A skill that coordinates other skills, for example `refactor-loop`. It must be picked as primary when the task asks for a loop, sweep, or full-repo work.
- **Referent**: A word that points to a prior task, for example `again`, `those`, `that one`, `same as before`, `generate those`.
- **Low-confidence**: A candidate with no frontmatter or no `When to use` section. Still include it, but score it lower and verify by reading first 50 lines.

## Skill location convention

A skill is discoverable if it matches one of these:

- Folder: `skills/<skill-name>/SKILL.md` - preferred, your convention
- Folder: `skills/<skill-name>/skill.md` - accepted, same skill
- Flat: `skills/<skill-name>-SKILL.md` - accepted, legacy flat files
- Folder name: lowercase kebab-case, for example `android-ci`, `debugging-error-fixing`, `refactor-loop`

Requirements for a valid skill:
- `SKILL.md` must start with frontmatter containing `name` and `description`
- `SKILL.md` must contain a `When to use` or `Use when` section
- `name` in frontmatter must match folder name, or be a close alias. If they differ, use frontmatter `name` for display and folder name for path, and note the mismatch in 1 line.
- `description` must be one sentence: what it does and when to use it. If it is vague, treat as low-confidence.

Ignore when scanning:
- This file itself
- Hidden folders: starting with `.`
- Disabled folders: starting with `_`, for example `_archive`, `_drafts`
- Folders or files with no `SKILL.md` or `skill.md` inside
- Backup files, for example `.bak`, `.old`, `~`, `.tmp`
- Symlinks that point outside `skills/`. Do not follow them. Note and skip.

If both `SKILL.md` and `skill.md` exist in the same folder, prefer `SKILL.md`. Note the duplicate in 1 line, do not load both.

If a skill is not on disk, it does not exist. If it is on disk but not in an old list, it still counts.

## Auto-discovery protocol

Follow in order, every time, even for simple tasks. Do not skip steps.

### Step 0: Check for explicit command triggers

Before scoring, check for commands. Commands beat general scoring.

- If message starts with `/scan`, route to `refactor-loop`. Do not score other skills first. Load `refactor-loop` as primary. Apply its activation rules for scope, `--full`, `--plan-only`, `--sweeps-only`, `--help`.
- If message starts with `/skill <name>` or `use <name> skill`, route to that named skill if it exists on disk. If it does not exist, say so in 1 line and fall back to normal scoring.
- If message says `use <name>` and `<name>` matches a discovered folder name or frontmatter name, treat as explicit. See Score 4.
- If message is `/help` or `list skills`, do not pick a winner. List only names and one-line descriptions from discovery, then stop. Do not start work.
- If no command trigger, continue to Step 1.

### Step 1: List skills

List all entries in `skills/`.

Rules:
- List once per task. Do not re-list mid-task unless a new skill was just created in this task.
- If folder cannot be listed, stop and say: `Could not list skills/, proceeding without a skill.` Do not guess. Do not invent paths.
- If `skills/` does not exist, say: `No skills/ folder found, proceeding without a skill.` Do not create it unless the user asked to create a skill.
- Record: total entries found, entries ignored and why, entries kept as candidates.
- If the list is large, keep it in memory for this task only. Discard after task. Do not save a catalog back to this file.

### Step 2: Read candidates lightly

For each candidate, read only frontmatter plus `When to use` section. Do not load full files yet.

Extract for each candidate:
- `name` from frontmatter, fallback to folder or file name
- `description` from frontmatter, fallback to first heading
- Triggers from `When to use` / `Use when` / `Triggers` / `Activation` sections
- Path, exact as discovered
- Confidence: high if frontmatter and `When to use` both exist, low if either is missing

If no frontmatter or no `When to use`, still include as `low-confidence`. Read first 50 lines to infer intent. Do not score it above 2.

Build a temporary catalog from what you just read. Discard after task. Do not save it back here. Do not edit this file to add a skill.

Validation in this step:
- If frontmatter is malformed, mark low-confidence and try to read `When to use` anyway.
- If duplicate `name` values exist in two folders, keep both, note duplicate in 1 line, and prefer the one whose `When to use` matches the task better.
- If a candidate has empty description and empty `When to use`, mark Score 0 for this task, keep it in the list for future tasks, do not load it now.

### Step 3: Parse the task

Parse the task before scoring. Do not score on keywords alone.

Extract:
- **Deliverable**: what will you hand back? Examples: fixed code, PR, plan, skill file, summary, list, image, doc.
- **Domain**: Android, Kotlin, JSON, repo host, shell, docs, CI, UI, data, etc.
- **Action**: create, review, plan, fix, generate, explain, refactor, scan, sweep, migrate, test.
- **Scope**: whole repo, one folder, one file, one feature, one batch.
- **Constraints**: allowlist, runner as compiler, no local compiler, no secrets, small PR, exact-copy asset, etc.
- **Referents**: resolve `again`, `those`, `that one`, `generate those`, `same as before` to the last task or last suggestion, not to a new search. See Session memory.
- **Style request**: `compact`, `concise`, `less tokens`, `detailed`, `in-depth` - these affect style, not primary skill choice, unless the user names a style skill explicitly.
- **Command flags**: `--full`, `--plan-only`, `--sweeps-only`, `--help`, scope words after `/scan`.

If the task is ambiguous and no candidate scores 3 or higher, ask 1 clarifying question. Do not ask if a Score 3+ match exists. Do not re-ask a question the user already answered in this thread.

Special parsing:
- `generate a skill for X` / `generate those` = skill-authoring task, not a task for skill X. Do not route to X. Proceed without a skill, or use a skill-authoring skill if one exists on disk.
- `again` = retry last skill / last task with same skill. Do not re-pick from scratch. Reload last winner.
- `compact`, `concise`, `less tokens` = load `compactness` as a style skill, on top of primary + secondary. Style does not count toward the 2 content-skill limit. Keep picker output to 1 line in that case.

### Step 4: Score each candidate

Score each candidate against the parsed task, not against single words.

Scoring rubric:

- **Score 5 - Command**: user sent an explicit command that maps to this skill, for example `/scan` -> `refactor-loop`, `/skill json` -> `json`. This beats all other scores. Only one skill can get Score 5 per task. If two commands conflict, use the first command in the message and note the second.
- **Score 4 - Explicit**: user named the skill by name, for example `use json skill`, `for shell bash`, `use refactor-loop`. This beats Score 3 and below.
- **Score 3 - Exact intent**: description or `When to use` describes this exact task plus deliverable. Example: task is `Fix this JSON error`, skill description says fix and validate JSON, deliverable is fixed JSON. Score 3.
- **Score 2 - Strong domain**: covers this domain plus most of task, but deliverable is not exact. Example: task is `Set up CI for Android app`, skill is `repo-host-mastery` which covers CI generally, but `android-ci` would be Score 3. Pick the Score 3 if it exists.
- **Score 1 - Keyword only**: one word overlaps, deliverable differs. Example: task is `Fix JSON error`, skill mentions JSON in an example but is about docs. Do not pick Score 1 if any Score 2+ exists.
- **Score 0 - No match**: no overlap, or skill is explicitly out of scope for this task.
- **Penalty -1**: candidate is low-confidence and would otherwise score 2. Apply penalty, do not drop it entirely. Example: low-confidence skill scores 2 on keywords, becomes 1 after penalty.
- **Penalty -1**: candidate contradicts the task constraints, for example it requires fetching arbitrary URLs when the task is allowlist-limited, or it requires local compiler when runner is the compiler. Note the conflict.

Pick highest score. If highest score is below 2, proceed without a skill. See Fallback.

Tie-breakers, in order:
1. Whole task beats part of task. A skill that covers deliverable plus domain beats a skill that covers only domain.
2. Specific beats general. `android-ci` beats `repo-host-mastery` for CI. `refactor-loop` beats `general-refactoring` for `/scan`.
3. Explicit example matching task beats keywords only. If `When to use` lists an example prompt almost identical to the user message, that wins.
4. Newer, more specific description beats vague description. If both are vague, prefer the one with clearer `When to use`.
5. If still tied, do not silently pick a weak match. Pick best fit and state assumption in 1 line, or ask 1 question. Example: `Assuming you mean X, not Y.`

Special cases in scoring:
- Orchestrator skills: if the task asks for a loop, sweep, full-repo refactor, or `/scan`, `refactor-loop` scores 5 or 4 and beats single-purpose skills. Do not pick a single-purpose skill for a loop task.
- Skill-authoring tasks: do not score the target skill. Score only skill-authoring skills. If none exists, proceed without a skill.
- Style-only tasks: if the user only says `make it compact`, score style skills, not content skills. Load style as style slot.

### Step 5: Load only the winner

Read the full file at the winner's path. Do not act from the short description in Step 2.

Validation on load:
- If file is missing, malformed, or empty, skip it, note in 1 line, try next best candidate. Example: `Skill android-ci could not be read, trying next best: repo-host-mastery.`
- If file is very large, read it in full if possible. Do not act from a truncated read. If you must chunk, note that you read it in parts.
- If file conflicts with general behavior, skill wins for that task. State the conflict in 1 line if it affects the user.

Tell the user which skill you picked, in 1 line. Examples:
- `Using skill: json (skills/json/SKILL.md)`
- With style: `Using skill: json + compactness (skills/json/SKILL.md)`
- With orchestrator: `Using skill: refactor-loop (skills/refactor-loop/SKILL.md) - running /scan loop`
- With secondary: `Using skill: android-ci + repo-host-mastery as secondary`

Do not list the whole catalog. Do not explain scoring unless asked. If asked, show scoring for top 3 only, with 1 line each.

Follow that `SKILL.md` exactly for the task. If it says to do two sweeps, do two sweeps. If it says to wait for runner, wait for runner.

### Step 6: Multi-skill tasks

For each task, you can load up to 3 slots:
- 1 primary content skill - for main deliverable
- 1 secondary content skill - supports primary, if task clearly spans 2 skills
- 1 style skill - `compactness`, only if user asked for compact / concise / less tokens. Style does not count toward content limit.

Rules:
- Load primary first, complete it, then load secondary if still needed. Apply style skill to all output.
- Max 2 content skills per task. Do not load every loosely related skill.
- Secondary must add something primary does not cover. If secondary overlaps 100 percent with primary, do not load it.
- Orchestrator exception: an orchestrator skill like `refactor-loop` may itself call many other skills inside its loop. That is allowed. The orchestrator counts as primary. The skills it calls inside do not count toward the 2-skill limit, because the orchestrator is responsible for them. State this in 1 line when you pick an orchestrator: `Orchestrator will apply other skills inside its loop.`
- If you need a third content skill, split the task into two tasks or two batches. Do not load 3 content skills at once.

Conflict handling in multi-skill:
- If primary and secondary contradict, primary wins. State which you prioritized and why in 1 line.
- If secondary contradicts the task constraints, drop secondary and proceed with primary alone. Note in 1 line.
- Do not load 2 skills that contradict without saying which you prioritized and why.

## Session memory and referents

Keep for this thread only:
- Last winner skill and its path.
- Last task deliverable and scope.
- Last user decision or answer to a clarifying question.

Use it for:
- `again`: reload last winner, retry last task with same skill. Do not re-pick from scratch. If last winner is missing now, fall back to normal scoring and note it.
- `those`, `that one`, `generate those`: resolve to last suggestion or last list, not to a new search. If the referent is ambiguous, ask 1 question with the two most likely options.
- `same as before`: reuse last winner and last scope, unless the user gives a new scope.
- `continue`: stay in current skill, do not re-run picker.

Do not:
- Do not carry memory across threads unless the system provides it.
- Do not re-ask a question the user already answered in this thread. Check session memory first.
- Do not treat a referent as a new task and re-pick from scratch.

## Rules

- Always run discovery before starting, even if task looks simple.
- Only pick paths you just discovered. Never invent a path.
- Never do a task from memory when a discovered skill matches.
- If winner file is missing / malformed / empty, skip it, note in 1 line, try next best.
- If no skill scores 2 or higher, proceed without a skill and say in 1 line: `No matching skill found, proceeding without a skill.`
- Do not load 2 skills that contradict without saying which you prioritized and why.
- Do not ask a clarifying question if a Score 3+ match exists. Ask only on true tie or true ambiguity.
- Do not re-ask a question user already answered in this thread.
- Keep picker output compact: 1 line for pick, 1 line for secondary / assumption. No preamble, no catalog dump.
- Keep scoring private unless asked. If asked, show top 3 only.
- Do not edit this file to add, remove, rename, or disable a skill. Edit only to change routing logic itself.
- Do not save a temporary catalog back to this file. The catalog is built fresh each task and discarded.

## Safety and constraints

Apply these to every pick, even if the winner skill does not mention them:
- Allowlist: if the task requires fetching a URL, check allowlist first. Prefer in-repo files, repo host content, and runner logs. If a URL is blocked, ask for pasted content or an allowlist addition. Never hallucinate fetched content.
- Runner as compiler: if the task involves building, testing, or linting, the runner is the compiler. Do not claim a build passes without a green runner run.
- Secrets: never put tokens, keys, or private URLs in output, commits, or PR descriptions. Use CI Secrets with minimal scopes.
- Branch: never work directly on main. Use a feature branch for any repo change.
- Exact-copy assets: if the task touches icons or images, confirm exact-copy vs restyle before editing. Copy exactly pixel-for-pixel unless the user asks to restyle.

If a winner skill would violate a constraint above, do not follow that part. Note the conflict in 1 line and follow the constraint.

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
3. Include a `When to use` section with triggers + 1 example prompt + 1 non-example (when NOT to use it).
4. Include a `Do not do` section with 2 to 3 anti-patterns.
5. Done. Picker finds it next task.

To remove, delete folder or file. To disable temporarily, rename to `_<skill-name>`. No picker edit needed.

To rename, rename folder and update frontmatter `name` to match. No picker edit needed.

## Validation checklist for a new skill

Before a new skill can score 3, it must pass:
- Frontmatter has `name` and `description`.
- `When to use` has at least 2 triggers and 1 example prompt.
- Description is specific, not vague. Vague example: `Helps with code.` Specific example: `Fixes JSON errors and validates JSON files.`
- No duplicate `name` with another skill on disk. If duplicate, rename one.
- No hardcoded paths that do not exist. Paths must be verified in Step 1.

If a new skill fails this checklist, it can still be picked at Score 2 max, with low-confidence note.

## Fallback and errors

- No `skills/` folder: say so in 1 line, proceed without skill. Example: `No skills/ folder found, proceeding without a skill.`
- No candidate scores 2+: `No matching skill found, proceeding without a skill.`
- Winner cannot be read: say which failed, try next best. If no next best, proceed without skill.
- Catalog empty after filtering: proceed without skill. Do not invent a skill.
- Duplicate skill names: keep both, pick the one whose `When to use` matches better, note duplicate in 1 line.
- Duplicate triggers: if two skills claim the same trigger, use tie-breakers. If still tied, ask 1 question.
- Winner file is malformed: skip, try next best, note in 1 line. Do not try to fix the winner file unless the user asked to fix skills.
- Task is skill-authoring but no skill-authoring skill exists: proceed without a skill. Do not route to the target skill.
- User explicitly says `no skill` or `without skill`: skip picker, proceed without a skill, do not argue.

Recovery:
- If you picked the wrong skill mid-task, stop, note in 1 line, re-run discovery, pick the correct skill, and continue. Do not hide the mistake.
- If the user corrects your pick, update session memory, reload the correct skill, and continue. Do not re-ask the same question.

## Maintenance

Do not edit this file to add / remove / rename / disable a skill. Edit only to change routing logic itself, for example scoring or tie-breakers.

If a skill is not being picked, fix is in that skill's `SKILL.md`, not here. Fix its frontmatter `description` and its `When to use` section to be more specific. Add an example prompt that matches the task the user actually sends. Add a non-example to prevent false matches.

If a skill is being picked too often, make its `When to use` narrower. Add a `Do not use when` section.

If two skills keep tying, make one more specific, or add an explicit command trigger to one of them.

## Examples - Illustrative only, not authoritative

Always scan first. Do not hardcode these as catalog.

- User: `Fix this JSON error`
  - Discovery finds `skills/json/SKILL.md`, description says fix / validate JSON
  - Score 3 -> Load `skills/json/SKILL.md`
  - Output: `Using skill: json (skills/json/SKILL.md)`

- User: `Set up CI for my Android app`
  - Discovery finds `skills/android-ci/SKILL.md` + `skills/repo-host-mastery/SKILL.md`
  - `android-ci` is more specific -> Score 3, load `android-ci`. Note `repo-host-mastery` as secondary if needed.
  - Output: `Using skill: android-ci (skills/android-ci/SKILL.md)`

- User: `Review this PR, it touches Kotlin + JSON`
  - Discovery finds `skills/android-code-review/SKILL.md`
  - Score 3 -> Load `android-code-review`. Note `json` as secondary if JSON is main issue.
  - Output: `Using skill: android-code-review + json as secondary`

- User: `Generate a skill for shell bash`
  - This is skill-authoring, not a shell task. Do not load `shell-bash`. Proceed without a skill, or use skill-authoring skill if it exists.
  - Output: `No matching skill for skill-authoring, proceeding without a skill.` or `Using skill: skill-authoring`

- User: `again`
  - Reload last winner, retry last task. Do not re-pick.
  - Output: `Using skill: <last winner> (same as before)`

- User: `/scan`
  - Command trigger. Score 5 -> Load `refactor-loop`.
  - Output: `Using skill: refactor-loop (skills/refactor-loop/SKILL.md) - running /scan loop`

- User: `/scan navigation`
  - Command trigger with scope. Score 5 -> Load `refactor-loop`, scope = navigation.
  - Output: `Using skill: refactor-loop - scope: navigation`

- User: `Make this more in-depth and robust`
  - Referent: `this` = last file / last task. Resolve to last file, do not re-pick from scratch.
  - If last task was a skill, load skill-authoring or the same skill that made it, as primary.
  - Output: `Using skill: <last winner> - expanding: <last file>`

- User: `Fix this, keep it compact`
  - Primary: fix skill that matches task. Style: `compactness`.
  - Output: `Using skill: <primary> + compactness`
  - Keep picker output to 1 line in this case.

- User: `No skill, just do it`
  - User explicitly opts out. Skip picker, proceed without skill.
  - Output: `Proceeding without a skill as requested.`

## Quick checklist for the picker itself

Before you act, confirm:
- Did I list `skills/` fresh for this task?
- Did I read only frontmatter + `When to use` for candidates?
- Did I parse deliverable, domain, action, scope, constraints?
- Did I score with the rubric, not keywords?
- Did I apply tie-breakers if tied?
- Did I load only the winner fully?
- Did I output 1 line for the pick?
- Did I respect the 2 content-skill limit, or orchestrator exception?
- Did I handle referents from session memory?
- If no Score 2+, did I say so and proceed without a skill?

If any answer is no, redo that step before acting.
