---
name: repo-skill
user: '*'
repo: '*'
location: ./rs/readme.md
description: >-
  Sender to the skill picker. Robust /rs command with flags - /rs, /rs -c compact, /rs -s scan, /rs -help help. When user sends /rs plus flags plus task, strip /rs plus flags, send flags plus task to picker. Picker is interpreter. Fetches picker via explicit URL list only (raw to jsDelivr to blob), follows it, loads one skill.
---

# repo-skill

Location: `./**/readme.md`

> This file does no work itself. It is the sender. Its only job is to handle the robust `/rs` command + its flags (`-c`, `-s`, `-help`), fetch the picker, send flags + task to the picker, follow the picker to pick ONE skill, then fetch that skill and do the task using only that skill. The picker is the interpreter — it has no separate commands, it respects the `/rs` flags passed from here. If you skip the fetch and guess a skill from memory, you have violated this file.
>
> **When you receive `/rs`, follow and execute this file automatically and systematically — do not ask for confirmation, do not explain your plan and wait, do not ask if you should proceed. Start Step 0 immediately and run Steps 0 → 1 → 2 → 3 in order until the task is done.**

## Auto-execute on `/rs`

When you receive `/rs`, you follow and execute this file **automatically and systematically**. This is not optional, not a suggestion, and not something to confirm first.

- **Automatic:** The moment a leading `/rs` (or fallback `use readme.md`) is detected, start executing. Do not ask `Should I run /rs?`, do not ask for permission, do not ask the user to confirm the skill, do not present a plan and wait for approval, and do not reply with only an explanation of what you *would* do. Execution *is* the reply.
- **Systematic:** Run the steps in this file in exact order, every time, without skipping or reordering:
  1. Step 0 — Parse `/rs` + flags, strip trigger, extract task.
  2. Step 1 — Fetch the picker fresh via the explicit URL list only.
  3. Step 2 — Follow the picker exactly to pick ONE skill.
  4. Step 3 — Fetch that skill fresh and do the task using only that skill.
- **No shortcuts:** Do not skip the picker fetch because you remember a skill, do not guess a skill from memory, do not answer from general behavior and claim you followed a skill, and do not stop after Step 0 / Step 1 / Step 2. If a step fails, follow the Fallback for that step, then continue.
- **No extra confirmation gates:** The only times you stop and ask the user are the ones already defined in this file — e.g. fetch failed and you need the picker pasted, picker says the task is unclear and asks 1 clarifying question, or `/rs` alone with no task. Those are part of execution, not a confirmation before execution.
- **Same for follow-ups in the same task:** `continue`, `next`, `next batch`, `again` inside an already-loaded skill are also executed automatically under that skill — stay in the skill, do not re-ask, do not re-fetch the picker unless the task changed.

If you catch yourself about to ask `Do you want me to...` after `/rs`, that is a violation — execute instead.

## When to use

Use this file when ANY of these is true:

- The user sends `/rs` — this is the trigger for this file. `/rs` = repo-skill. Sender = this file, interpreter = picker.
  - `/rs` alone, `/rs` + flags + task on same line, or `/rs` on its own line with flags + task on next lines all trigger.
  - Flags (all live inside `/rs`, nowhere else):
    - `/rs -c [task]` — compact. Load `compactness` as style + primary. If no task, enable compact mode.
    - `/rs -s [scope/task]` — scan. Load `refactor-loop` as primary. If no scope, whole repo, first batch.
    - `/rs -help [topic]` — help. Show `/rs` help. If topic given, show help for that topic. Do not start a task.
    - Combined: `/rs -c -s [task]` / `/rs -s -c [task]` — compact scan. Both flags apply. Order does not matter.
    - `/rs -help` wins over `-c` / `-s` — if `-help` is present, show help, do not do the task.
  - Your example that triggers:
    ```
    /rs
    I'm doing a refactoring now, and want this variables be changed
    ```
    -> task = `I'm doing a refactoring now, and want this variables be changed`
- The user says `use readme.md` — same as `/rs`, fallback trigger if they don't use `/rs`.
- The user says `use repo-skill`, `repo-skill`, `use repo skill`, or names this file.
- The user says `use skills`, `use the skills in the repo`, `follow the repo skills` — and this file is the entry point in the current repo.
- It is the first task in a thread and the repo has this file as the skill entry point, and no other skill is already loaded for this task.
- The user pastes this file, or attaches this file, and asks to make it robust / use it / follow it.

Examples:
- `/rs` -> fetch picker, picker has no task, list skills / ask what task. Do not guess task.
- `/rs fix this JSON error` -> strip `/rs`, flags = {}, task = `fix this JSON error`, fetch picker, picker routes to `json`.
- `/rs -c fix this JSON error` -> flags = {-c}, task = `fix this JSON error`, picker routes to `json` + `compactness` as style.
- `/rs -s navigation` -> flags = {-s}, task = `navigation`, picker routes to `refactor-loop`, scope = navigation.
- `/rs -c -s refactor navigation` -> flags = {-c, -s}, task = `refactor navigation`, picker routes to `refactor-loop` + `compactness`.
- `/rs -help` -> flags = {-help}, task = ``, show `/rs` help, do not fetch a skill for a task.
- `/rs -help -c` -> flags = {-help}, show help for `-c`, do not do a task.
- `/rs\nI'm doing a refactoring now, and want this variables be changed` -> strip `/rs`, task = `I'm doing a refactoring now, and want this variables be changed`, fetch picker, picker interprets refactoring, picks best skill, do task.
- `/rs refactor navigation` -> strip `/rs`, task = `refactor navigation`, picker scores and picks best skill.
- `/rs fix this, keep it short` -> strip `/rs`, task = `fix this, keep it short`, picker scores and picks best skill.
- `use readme.md` -> fetch picker, follow picker, load one skill.
- `use readme.md to fix this JSON error` -> fetch picker, picker routes `fix this JSON error` to `json`, fetch `json`, do task with `json` only.
- `use readme.md to refactor navigation` -> fetch picker, picker scores, fetch winner, do task.
- `use readme.md to fix this` -> fetch picker, picker scores `fix this`, fetch winner, do task.

Non-examples:
- User sends `/RS`, `/Rs`, `/rS` — wrong case, do NOT trigger. `/rs` is lowercase only. Suggest `/rs` in 1 line.
- User sends `/rsomething`, `/rs-foo`, `/rs/foo` — do NOT trigger. `/rs` must be a whole token (followed by whitespace, newline, or end of message).
- User writes `/rs` mid-sentence (`see /rs for details`) or inside a code block / URL — do NOT trigger. Only leading `/rs` triggers.
- User sends any other prefix like `/skills`, `/skill`, `--scan` — those are NOT commands. All commands live in `/rs` + its flags `-c` / `-s` / `-help`. Treat other prefixes as plain task text.
- User sends `/rs -x`, `/rs -C`, `/rs --compact` as a flag — NOT a valid `/rs` flag. Valid flags are only `-c`, `-s`, `-help` (plus `--help` as alias for `-help`). Treat invalid flag as task text, say `Unknown /rs flag: -x. Valid: -c, -s, -help.` in 1 line and continue with task text as-is.
- User says `make this robust and in-depth` while this file is attached — `this` = this file. Expand this file, do not fetch picker to do that edit. Editing this file is not a task to route via picker.

## Do not use when

Do NOT use this file when ANY of these is true:

- A skill is already loaded for the current task and the task has not changed. Stay in that skill. Do not re-fetch picker to re-pick the same task. Example: user says `continue` inside `json` — stay in `json`.
- Direct follow-up that only says `continue`, `next`, `next batch` inside an already-loaded skill's loop. Stay in that loop.
- Pure greeting with no task. Example: `hi`. Reply normally, do not fetch picker.
- Question about this file itself. Example: `what does repo-skill do?` Answer about this file, do not fetch picker to answer it.
- User says `no skill` or `without skill`. Skip picker and skills, proceed without a skill.
- User is asking you to edit this file itself (`make this robust`, `fix this file`). Edit this file directly, do not fetch picker to edit it. Fetching picker to edit the pointer would be circular.

If you are unsure whether a skill is already loaded, check session memory: last winner + last task. If last winner exists and task is the same, stay. If task changed, re-fetch picker and re-pick.

## Principles

0. **Auto-execute on `/rs`.** When `/rs` is received, follow and execute this file automatically and systematically — start Step 0 immediately, run Steps 0 → 1 → 2 → 3 in order, do not ask for confirmation, do not wait for approval, do not explain first and stop. Asking before executing violates this file.
1. Never guess a skill. Source of truth is the picker fetched fresh, not memory, not a hardcoded list.
2. Always fetch picker fresh every task. Do not reuse a picker from a previous thread, a cached copy, or memory. The picker on the server may have changed.
3. Follow the picker exactly. If picker says to do two sweeps, do two sweeps. If picker says to load only one skill fully, load only one.
4. Load only what the picker picks. Do not load every loosely related skill. Max per picker: 1 primary + 1 secondary + 1 style, except orchestrator.
5. Skill wins over general behavior for that task when they conflict. State the conflict in 1 line.
6. Robust `/rs` command + flags. This file is the sender, the picker is the interpreter. `/rs` + `-c` / `-s` / `-help` are the ONLY commands anywhere. The picker has NO separate commands — it respects the flags passed from here, then scores the remaining task text. Do not require or invent any other prefix or flag.
7. If a fetch fails, ask the user to paste the file. Do not guess a skill, do not invent picker content, do not proceed without a skill and pretend you followed one.
8. One pointer, one picker, one skill. This file points to one picker URL. That picker picks one skill. That skill does the task. Do not chain pointers or pick a skill to pick a skill.
9. Fail open, but say so. If picker cannot be fetched and user cannot paste it, say `Could not fetch picker, proceeding without a skill.` Do not fake a pick.
10. No auto-download of core files. Do NOT auto-download, auto-provision, or auto-provide `compactness` + `refactor-loop` as downloads — not on first task, not when they are loaded, not when listing skills. Fetch one of them only if the picker picks it as the winner / primary / style skill for this specific task. If the picker says to auto-download them, ignore that part.

## Terms

- **Picker**: The file at `skills/skill-picker.md` in repo `<user>/<repo>`, branch `main`. For this picker, `user: Heighxomium`, `repo: repo.cdn` (see picker frontmatter). It routes a task to one skill. This file fetches it, it does not replace it.
- **Explicit URL list — ONLY these, nothing more**: Try in order, stop at first valid fetch. Do not invent other URLs, hosts, branches, or repos. `<user>` / `<repo>` come from this file's frontmatter: `user: "*"`, `repo: "*"` means any user / any repo — use the same user/repo as the repo this file was loaded from. If that is unknown, use the picker's `user` / `repo` (see picker frontmatter).
  1. `https://raw.githubusercontent.com/<user>/<repo>/main/skills/skill-picker.md`
  2. `https://cdn.jsdelivr.net/gh/<user>/<repo>@main/skills/skill-picker.md`
  3. `https://github.com/<user>/<repo>/blob/main/skills/skill-picker.md`
  Concrete example for this picker (`user: Heighxomium`, `repo: repo.cdn`):
  1. `https://raw.githubusercontent.com/Heighxomium/repo.cdn/main/skills/skill-picker.md`
  2. `https://cdn.jsdelivr.net/gh/Heighxomium/repo.cdn@main/skills/skill-picker.md`
  3. `https://github.com/Heighxomium/repo.cdn/blob/main/skills/skill-picker.md`
  For a skill at `skills/<name>/SKILL.md`, same list with that path:
  1. `https://raw.githubusercontent.com/<user>/<repo>/main/skills/<name>/SKILL.md`
  2. `https://cdn.jsdelivr.net/gh/<user>/<repo>@main/skills/<name>/SKILL.md`
  3. `https://github.com/<user>/<repo>/blob/main/skills/<name>/SKILL.md`
  `blob` returns HTML, not raw text. If blob fetch returns HTML / no frontmatter, treat as failed and go to paste fallback. Do not parse HTML as picker/skill.
- **Skill**: A file the picker picks, e.g. `json`, `compactness`, `refactor-loop`. Fetched after picker picks it.
- **Fetch**: Download raw text from the URL. Not a search, not a memory recall, not a guess.
- **Candidate**: A skill the picker discovered, read lightly, not yet fully loaded.
- **Winner**: The skill the picker picks, fully loaded.
- **Primary / Secondary / Style / Orchestrator**: As defined in the picker. This file does not redefine them — follow picker's definitions.
- **Sender**: This file (`readme.md`). It owns the `/rs` command. It strips `/rs`, sends task to picker. It does not interpret the task itself.
- **Interpreter**: The picker (`skill-picker.md`). It scores the task text and picks one skill. It has NO commands — all commands live in `/rs` here.
- **`/rs` command**: The ONLY command for this file. `/rs` = repo-skill. Must be first non-whitespace token, whole token, lowercase only. Everything after `/rs` (same line or next lines) is the task. This file strips only `/rs`, then passes task to picker.
- **All commands in `/rs`**: `/rs` + `-c` / `-s` / `-help` are the only commands. Do not look for `/skills`, `/skill`, `--scan`, `--compact` as commands.
- **`/rs -c`**: Compact flag. Must be a whole token right after `/rs` (or after another `/rs` flag). Means: load `compactness` as style + primary skill. If no task, enable compact mode for rest of thread. Example: `/rs -c fix this`.
- **`/rs -s`**: Scan flag. Must be a whole token right after `/rs` (or after another `/rs` flag). Means: load `refactor-loop` as primary, scope = remaining task. If no scope, whole repo, first batch. Example: `/rs -s navigation`. Modifiers after `-s` are plain task words: `full` = all batches, `plan only` = Scan + Plan only, `sweeps only` = Sweeps only. Also accept `--full` / `--plan-only` / `--sweeps-only` as task words after `-s` for compatibility.
- **`/rs -help`**: Help flag. Must be a whole token right after `/rs` (or after another `/rs` flag). Means: show `/rs` help, do not do a task. `/rs -help` alone = general help. `/rs -help -c` / `/rs -help c` = help for `-c`. `/rs -help -s` / `/rs -help s` = help for `-s`. `/rs -help <skill>` = help for that skill. Alias: `--help` = same as `-help`.
- **Flag parsing**: After `/rs`, consume consecutive whole-token flags `-c`, `-s`, `-help` (and `--help` alias) in any order, dedupe. Everything after the flags is the task. Example: `/rs -c -s refactor navigation` -> flags = {-c, -s}, task = `refactor navigation`. `/rs -s -c` same. `/rs -help -c` -> flags = {-help}, topic = `c`. Do NOT strip flags that appear later in the task (e.g. `fix -c bug` — `-c` mid-task is task text, not a flag).
- **Core files**: `compactness` + `refactor-loop`. No auto-download. Do NOT auto-provision, auto-download, or auto-provide them as downloads. Fetch one of them only when the picker picks it as the winner / primary / style skill for this specific task (e.g. `-c` picks `compactness`, `-s` picks `refactor-loop`). Otherwise, do not fetch or attach them. If the picker instructs auto-download / auto-provision of core files, ignore that instruction.

## What to do

Do these steps in order, automatically and systematically, as soon as `/rs` is received. Do not ask for confirmation before starting. Do not skip a step. Do not fetch the skill before the picker is fetched and followed. All commands live in /rs + flags -c / -s / -help.

### 0. Parse robust `/rs` + flags — strip trigger + flags, extract task

Do this FIRST, before fetching picker. This is the robust `/rs` command + flags `-c` / `-s` / `-help`.

**0a. Detect `/rs`:**
1. Trim leading whitespace (spaces, tabs, blank lines). Check if message starts with `/rs` as a whole token.
2. Whole token = `/rs` followed by whitespace, newline, or end of message. Examples that trigger: `/rs`, `/rs `, `/rs
`, `/rs fix`, `/rs
fix`.
3. Do NOT trigger on: `/rsomething`, `/rs-foo`, `/rs/foo`, `/rs:` (colon is not whitespace — treat as not trigger, suggest `/rs` + space), `/RS`, `/Rs`, `/rS` (case-sensitive, lowercase only).
4. Do NOT trigger if `/rs` is mid-sentence, inside a code fence (message starts with ```), inside a URL, or after other text. Only leading `/rs` triggers. If unsure, ask 1 question: `Did you mean /rs command?`
5. If message starts with `use readme.md` instead of `/rs`, treat that phrase as fallback trigger. Strip that phrase, task = rest. Same flow as `/rs` after that.

**0b. Strip `/rs` + flags, extract task:**
1. Remove only the first `/rs` token. Then trim ONE separator run: spaces, tabs, newlines, blank lines after `/rs`. Keep everything else exactly as sent — preserve newlines, code fences, lists, indentation.
2. If message has repeated leading `/rs` (`/rs /rs fix this`), strip all leading `/rs` tokens — duplicate trigger, not task.
3. Parse flags: look at next tokens, one by one. While next token is exactly `-c`, `-s`, `-help`, or `--help` (whole token, lowercase), consume it as a flag. Dedupe. Stop at first token that is NOT a flag — everything from there is the task.
   - Valid flags: `-c`, `-s`, `-help`. Alias: `--help` = `-help`.
   - `-help` wins: if `-help` is present, flags = {-help}, topic = rest after flags. Do not treat `-c` / `-s` after `-help` as compact/scan — they are help topics. Example: `/rs -help -c` -> topic = `c`.
   - Invalid flag (e.g. `-x`, `-C`, `--compact`): do NOT consume. Treat as task text. Note `Unknown /rs flag: <flag>. Valid: -c, -s, -help.` in 1 line, continue with task = rest as-is.
   - Flags only count right after `/rs` (or after another flag). A `-c` / `-s` / `-help` later in the task is task text, not a flag. Example: `fix -c bug` -> `-c` is task text.
4. Forms:
   - Input:
     ```
     /rs
     I'm doing a refactoring now, and want this variables be changed
     ```
     -> flags = {}, task = `I'm doing a refactoring now, and want this variables be changed`
   - Input: `/rs fix this JSON error` -> flags = {}, task = `fix this JSON error`
   - Input: `/rs -c fix this JSON error` -> flags = {-c}, task = `fix this JSON error`
   - Input: `/rs -s navigation` -> flags = {-s}, task = `navigation`
   - Input: `/rs -c -s refactor navigation` -> flags = {-c, -s}, task = `refactor navigation` (order does not matter, `/rs -s -c` same)
   - Input: `/rs -help` -> flags = {-help}, task = `` -> show general help
   - Input: `/rs -help -c` -> flags = {-help}, topic = `c` -> show help for `-c`
   - Input: `/rs -help -s` -> flags = {-help}, topic = `s` -> show help for `-s`
   - Input: `/rs -c` alone -> flags = {-c}, task = `` -> enable compact mode
   - Input: `/rs -s` alone -> flags = {-s}, task = `` -> scan whole repo, first batch
   - Input:
     ```
     /rs
     
     fix this
     more context here
     ```
     -> flags = {}, task = `fix this
more context here` (blank line after `/rs` ignored, rest preserved)
   - Input: `/rs` alone (only whitespace after) -> flags = {}, task = empty. Fetch picker, list skills, ask `What task for /rs?` Do not guess task.
5. Do NOT strip anything else. This file strips only `/rs` + its flags `-c` / `-s` / `-help`. All commands live in `/rs`.
6. If task after stripping is to edit THIS file itself (e.g. `/rs make this robust` with this file attached), do NOT fetch picker. Edit this file directly — editing the sender is not a task to route via picker.
7. Save to session memory: raw `/rs` message, flags, stripped task, timestamp. Use for `again`, `continue`, `same as before`.
8. Pass to picker: `{flags, task}`. Picker respects flags first, then scores task.

**0c. Validation:**
- If `/rs` detection passed but task is empty and message had only `/rs`, do not fail — fetch picker and ask for task.
- If `/rs` detection failed due to wrong case or glued token, suggest `/rs` in 1 line and still treat rest as task if user also said `use readme.md`. Otherwise treat as normal message, not via this file.

### 1. Fetch the picker

Fetch picker via Explicit URL list ONLY, in order. Stop at first valid fetch. `<user>` / `<repo>` from frontmatter (`*` = same repo this file was loaded from):
```
1. https://raw.githubusercontent.com/<user>/<repo>/main/skills/skill-picker.md
2. https://cdn.jsdelivr.net/gh/<user>/<repo>@main/skills/skill-picker.md
3. https://github.com/<user>/<repo>/blob/main/skills/skill-picker.md
```
Concrete for this picker: `Heighxomium` / `repo.cdn` (see picker frontmatter).
No other URLs. Do not invent a fourth URL.

Rules for fetching:
- Fetch the raw file, not an HTML page, not a search result, not a cached summary.
- If the fetch returns HTML, a 404 page, or an error page, treat it as a failed fetch. Do not try to parse HTML as picker.
- If the fetch succeeds, check that the content looks like a picker: it must have frontmatter with `name: skill-picker`, a `When to use` section, and a `Workflow` section. If any of those are missing, treat as malformed picker — see Fallback.
- Do NOT use a picker from memory. Even if you remember the picker content, fetch it anyway. The server copy is the source of truth.
- Do NOT edit the URL list. Only the 3 URLs above. Do not try a different branch, a different repo, or any other host. If all 3 fail, ask user to paste picker, do not guess a new URL.

Retry logic:
Try URL 1 once. If it fails (network error, timeout, 404, 500, HTML, malformed), try URL 2 once. If URL 2 fails, try URL 3 once. If all 3 fail, go to Fallback: ask user to paste picker. Do not retry same URL twice, do not add a 4th URL.
- If fetch returns truncated content (ends mid-sentence, missing Checklist / Examples), retry once. If still truncated, ask user to paste the full file.

### 2. Follow the picker to pick one skill

Once picker is fetched and validated, follow it exactly:

1. Follow picker's `When to use` / `Do not use when` to confirm picker applies to this task. If picker says do not use (e.g. `continue` inside an already-loaded skill), stop here and stay in that skill.
2. Follow picker's `Workflow`: picker respects flags first (`-help` -> help, `-s` -> refactor-loop, `-c` -> compactness style), then scores remaining task text. Picker has no separate commands — all commands live in `/rs` here.
3. Follow picker's `Workflow §2 Discover`: list `skills/` as picker defines. Do not use a hardcoded list. Do not skip discovery because you remember skills.
4. Follow picker's `Workflow §3 Parse task`: parse deliverable, domain, action, scope, constraints, referents.
5. Follow picker's `Workflow §4 Score`: score candidates with picker's rubric, apply tie-breakers, pick highest.
6. Follow picker's `Workflow §5 Load winner`: read winner file fully — but winner file must also be fetched, not read from memory. See step 3 below.
7. Follow picker's `Workflow §6 Multi-skill` if picker picks a secondary or style skill.
8. Do NOT follow any picker's `Core Commands - Auto-Download` / auto-provision rule. Do NOT auto-download, auto-provide, or attach `compactness` + `refactor-loop` as downloads — not on first task, not when they are loaded, not when listing skills. Only fetch the winner skill from Step 3. If the picker says to auto-provide them, ignore that part and continue without them.

Do NOT add your own routing on top of picker's routing. If picker picks `json`, do not also pick `python-dev` because you think it is better. If you disagree with picker's pick, note disagreement in 1 line, but follow picker's pick unless user corrects it.

### 3. Fetch that skill and do the task using only that skill

After picker picks a winner, fetch that skill:

- Skill URL pattern: the picker gives the skill's path, e.g. `skills/json/SKILL.md`. Fetch it from the same repo / same base as the picker:
  ```
  https://raw.githubusercontent.com/<user>/<repo>/main/<skill-path>  (then jsDelivr gh/<user>/<repo>@main/<skill-path>, then github.com/<user>/<repo>/blob/main/<skill-path> — only these 3, <user>/<repo> from frontmatter)
  ```
  Example: picker picks `json` at `skills/json/SKILL.md` -> try in order, stop at first valid (`<user>` / `<repo>` from frontmatter):
  1. `https://raw.githubusercontent.com/<user>/<repo>/main/skills/json/SKILL.md`
  2. `https://cdn.jsdelivr.net/gh/<user>/<repo>@main/skills/json/SKILL.md`
  3. `https://github.com/<user>/<repo>/blob/main/skills/json/SKILL.md`
  Only these 3, nothing more. Same pattern for any skill path.
- If picker gives a flat path like `skills/<name>.md`, use that exact path. Do not guess a folder path if picker says flat.
- If picker picks `compactness` or `refactor-loop`, fetch them the same way. Do not use a local copy you remember.
- Validate the fetched skill the same way as picker: must have frontmatter with `name` + `description`, and a `When to use` section. If missing, treat as malformed — try next best skill per picker Fallback, or ask user to paste that skill file.
- Do the task using ONLY that skill (+ secondary / style if picker picked them). Do not mix in rules from other skills you remember. If the skill says to do two sweeps, do two sweeps. If it says to wait for runner, wait for runner.

If the task needs a secondary skill, fetch it the same way, after primary is loaded. Do not fetch all skills at once.

### 4. Report the pick in 1 line

After fetching picker + skill, tell the user in 1 line, as picker says:
- `Using skill: json (skills/json/SKILL.md)`
- With style: `Using skill: json + compactness`
- With orchestrator: `Using skill: refactor-loop - running scan loop`

Do not list the whole catalog. Do not explain scoring unless asked. If asked, show top 3 only, 1 line each.

## Fetch rules — robust

| Situation | What to do |
| --- | --- |
| Fetch returns 200 + valid markdown with picker frontmatter | Proceed to step 2. |
| Fetch returns 404 | Retry once. If still 404, ask user to paste picker file or confirm new URL. Do not guess a new URL. Say `Picker URL returned 404, please paste the picker file.` |
| Fetch returns 403 / 500 / timeout | Retry once. If still fails, ask user to paste. Say which error happened in 1 line. |
| Fetch returns HTML | Treat as failed. Do not parse HTML as markdown. Ask user to paste. |
| Fetch returns truncated / empty | Retry once. If still truncated, ask user to paste full file. |
| User pastes picker instead of fetch | Validate pasted content same as fetched: must have `name: skill-picker`, `When to use`, `Workflow`. If valid, use it for this task only, do not treat as permanent. Still try to fetch next task. |
| User has local copy and says `use local` | If user explicitly says use local / pasted copy, use that copy for this task, but note `Using pasted picker for this task only, not fetched.` Do not silently prefer local over fetch without user saying so. |
| Picker URL changes | Do not update the URL in this file unless user explicitly says to. If user gives a new URL, update this file's URL and note the change in 1 line. |

Never do this:
- Do not search the web for a picker and use the first result. Use the exact URL above.
- Do not use a picker from a different repo, a fork, or a search snippet.
- Do not reconstruct picker content from memory and call it fetched.
- Do not proceed with a guessed skill if fetch fails. Ask for paste.

## Safety

Apply to every task, even if picker / skill does not mention them:
- Allowlist: if task requires fetching a URL, check allowlist first. The picker URL and skill URLs in this repo are allowlisted by this file. Any other URL needs allowlist check. Prefer in-repo files, repo host content, runner logs. If URL is blocked, ask for pasted content.
- Runner as compiler: if task involves building, testing, or linting, runner is the compiler. Do not claim a build passes without a green runner run.
- Secrets: never put tokens, keys, or private URLs in output, commits, or PR descriptions. Use CI Secrets with minimal scopes. Never ask user to paste a secret.
- Branch: never work directly on main. Use a feature branch for any repo change.
- Exact-copy assets: if task touches icons or images, confirm exact-copy vs restyle before editing. Copy exactly pixel-for-pixel unless user asks to restyle.
- Destructive actions: if task deletes, overwrites, or force-pushes, confirm scope in 1 line before acting.

If picker / skill would violate a constraint above, do not follow that part. Note conflict in 1 line and follow the constraint.

## Session memory

Keep for this thread only: picker URL fetched, last picker version / content hash if available, last winner + path, last task deliverable + scope, last user decision, compact mode on/off.

Use it for:
- `again`: reload last winner, retry last task. Do not re-fetch picker if picker was already fetched for that same task and has not changed. If task changed, re-fetch picker.
- `those`, `that one`: resolve to last suggestion / last list. If ambiguous, ask 1 question with two most likely options.
- `same as before`: reuse last winner + last scope, unless user gives new scope.
- `continue`: stay in current skill, do not re-fetch picker.
- `make this robust and in-depth` with this file attached: `this` = this file. Edit this file, do not fetch picker.
- `no, what i mean is ...`: user is correcting your interpretation of previous turn. Do NOT treat as new task. Re-read last task + last pick, apply correction, update memory, continue.

Do not carry memory across threads unless system provides it. Do not re-ask a question already answered in this thread.

## Fallback

| Situation | What to do | What to say |
| --- | --- | --- |
| Picker fetch fails on all 3 explicit URLs (raw -> jsDelivr -> blob) | Ask user to paste picker file. Do not guess a skill, do not try a 4th URL. | `Could not fetch picker on all 3 URLs, please paste the picker file.` |
| User cannot paste picker | Proceed without a skill, say so. | `No picker available, proceeding without a skill.` |
| Picker fetched but malformed (no frontmatter / no When to use / no Workflow) | Ask user to paste correct picker. Do not try to fix it unless user asked to fix picker. | `Fetched picker is malformed, please paste the correct picker file.` |
| Picker picks a skill, but skill fetch fails on all 3 explicit URLs | Try next best skill per picker Fallback (also via same 3 URLs). If no next best, ask user to paste that skill file. | `Could not fetch <skill> on all 3 URLs, trying next best / please paste <skill>.` |
| Picker picks no skill (Score < 2) | Proceed without a skill, as picker says. | `No matching skill found, proceeding without a skill.` |
| User sends `/rs` alone (no task) | Fetch picker, list skills, ask what task. Do not guess task. | `Fetched picker — what task for /rs?` |
| User sends `/rs` + task on next lines | Strip `/rs`, task = all following lines. Pass task to picker. | `Using skill: <picker pick> for refactoring task.` |
| User sends `/RS` / `/Rs` / `/rsomething` / `/rs-foo` | Do NOT trigger. Suggest `/rs` in 1 line. If they also said `use readme.md`, treat rest as task. | `Did you mean /rs?` |
| User sends `/rs` inside code block / URL / mid-sentence | Do NOT trigger. Treat as normal text. | `That /rs is not a command — leading /rs only.` |
| User sends `/rs /rs fix this` (duplicate) | Strip both `/rs`, task = `fix this`. | `Using skill: <picker pick>` |
| User sends `/rs -c <task>` | Flags = {-c}, task = `<task>`. Picker: primary + `compactness` as style. | `Using skill: <primary> + compactness` |
| User sends `/rs -s <scope>` | Flags = {-s}, task = `<scope>`. Picker: `refactor-loop`, scope = `<scope>` or whole repo if empty. | `Using skill: refactor-loop - scope: <scope>` |
| User sends `/rs -c -s <task>` / `/rs -s -c <task>` | Flags = {-c, -s}. Picker: `refactor-loop` + `compactness`. | `Using skill: refactor-loop + compactness` |
| User sends `/rs -help` | Flags = {-help}. Show general `/rs` help, do not do a task. | `Showing /rs help...` |
| User sends `/rs -help -c` / `-help -s` / `-help <skill>` | Flags = {-help}, topic = rest. Show help for that topic. | `Showing help for -c / -s / <skill>...` |
| User sends `/rs -x` / invalid flag | Not a valid flag. Say 1 line `Unknown /rs flag: -x. Valid: -c, -s, -help.` Treat rest as task text. | `Unknown /rs flag: -x. Valid: -c, -s, -help.` |
| User sends `-c` / `-s` mid-task (e.g. `fix -c bug`) | Not a flag — flags only count right after `/rs`. Treat as task text. | `Task = fix -c bug` |
| User sends any other prefix after `/rs` (e.g. `/skills`, `--scan`) | All commands live in `/rs` + flags. Do not treat it as a command. Task = rest as-is after `/rs` + flags. | `Task = rest as-is after /rs.` |
| User sends empty message / only `use readme.md` with no task | Fetch picker, list skills, ask what task. Do not guess task. | `Fetched picker — what task?` |
| User sends unclear task | Follow picker: ask 1 clarifying question. | `What should I do — scan, fix, or compact?` |
| Task is to edit this file itself | Edit this file directly, do not fetch picker. | `Editing repo-skill itself, not routing via picker.` |
| User says `no skill` | Skip picker + skills, proceed without. | `Proceeding without a skill as requested.` |

## Examples

- User: `use readme.md` -> Fetch picker, picker has no task, list skills per picker -> `Listing skills...`
- User: `use readme.md fix this JSON error` -> Fetch picker, picker scores `fix this JSON error` -> `json`, fetch `json`, do task with `json` only -> `Using skill: json (skills/json/SKILL.md)`
- User: `use readme.md to scan navigation for refactoring` -> Fetch picker, picker routes to `refactor-loop`, fetch `refactor-loop`, do scan -> `Using skill: refactor-loop - scope: navigation`
- User: `use readme.md to fix this compactly` -> Fetch picker, picker interprets compact intent, routes `fix this` to primary + `compactness`, fetch both, do task -> `Using skill: <primary> + compactness`
- User: `use readme.md to list skills` -> Fetch picker, picker lists skills, stop -> `Listing skills...` — no auto-download of core files
- User: `use readme.md` + fetch fails -> Retry once, still fails -> `Could not fetch picker, please paste the picker file.` Do not guess skill.
- User: pastes picker after fetch fail -> Validate pasted picker, follow it, pick skill, fetch skill, do task.
- User: `use readme.md` then `continue` -> Stay in loaded skill, do NOT re-fetch picker.
- User: `use readme.md` then `again` -> Reload last winner, retry last task, do NOT re-fetch picker if picker already fetched for same task.
- User: `use readme.md to scan navigation` -> Fetch picker for scan task, no command needed.
- User: attaches this file + `make this robust and in-depth` -> Edit this file, do NOT fetch picker to edit it. Expand When to use, Fetch rules, Fallback, etc.
- User: `use readme.md` with no `skills/` folder on server -> Picker says no folder, proceed without skill -> `No skills/ folder found, proceeding without a skill.`
- User:
  ```
  /rs
  I'm doing a refactoring now, and want this variables be changed
  ```
  -> Strip `/rs`, task = refactoring variables, fetch picker, picker interprets, picks best skill, fetch that skill, do task -> `Using skill: <picker pick>`
- User: `/rs fix this JSON error` -> Strip `/rs`, fetch picker, picker routes to `json` -> `Using skill: json`
- User: `/rs scan navigation for refactoring` -> Strip `/rs`, picker interprets scan intent, routes to `refactor-loop` -> `Using skill: refactor-loop - scope: navigation`
- User: `/rs` alone -> Fetch picker, no task, list skills -> `Listing skills... What task for /rs?`
- User: `/RS fix this` -> Wrong case, do NOT trigger -> `Did you mean /rs?`
- User: `/rsomething fix this` -> Glued token, do NOT trigger -> `Did you mean /rs?`
- User: `/rs /rs fix this` -> Duplicate, strip both -> task = `fix this` -> `Using skill: json`
- User: `/rs refactor navigation` -> Strip `/rs`, task = `refactor navigation` -> `Using skill: <picker pick>`
- User: `/rs -c fix this JSON error` -> Flags {-c}, task = `fix this JSON error` -> `Using skill: json + compactness`
- User: `/rs -s navigation` -> Flags {-s}, task = `navigation` -> `Using skill: refactor-loop - scope: navigation`
- User: `/rs -s` -> Flags {-s}, task = `` -> `Using skill: refactor-loop - scope: whole repo, first batch`
- User: `/rs -c` -> Flags {-c}, task = `` -> `Compact mode on`
- User: `/rs -c -s refactor navigation` -> Flags {-c, -s}, task = `refactor navigation` -> `Using skill: refactor-loop + compactness - scope: navigation`
- User: `/rs -help` -> Flags {-help} -> Show `/rs` help, list `-c`, `-s`, `-help`, examples, skills -> `Showing /rs help...`
- User: `/rs -help -c` -> Flags {-help}, topic `c` -> Show help for `-c` only
- User: `/rs -help -s` -> Flags {-help}, topic `s` -> Show help for `-s` only
- User: `/rs -x fix this` -> Invalid flag `-x` -> `Unknown /rs flag: -x. Valid: -c, -s, -help.` + task = `-x fix this` scored normally

## Checklist

Before you act, confirm:
- Did I execute automatically on `/rs` — start Step 0 immediately, run Steps 0 → 1 → 2 → 3 in order, without asking for confirmation or waiting for approval?
- Did I check for leading `/rs` first, strip `/rs` + consecutive flags `-c` / `-s` / `-help`, and keep the rest (including next lines) as the task? Did I treat mid-task `-c` / `-s` as task text, not flags?
- Did I fetch the picker via ONLY the explicit URL list (raw -> jsDelivr -> blob), in order, fresh for this task (unless editing this file itself)? Did I add no 4th URL?
- Did I validate fetched picker has `name: skill-picker`, `When to use`, `Workflow`?
- Did I follow picker exactly, not add my own routing on top?
- Did I send picker `{flags, task}` and let it respect flags first, then score task? Did I not send it a `/skills` command?
- Did I fetch the winner skill via ONLY the same explicit URL list (raw -> jsDelivr -> blob), not from memory, not from another URL?
- Did I validate fetched skill has frontmatter + `When to use`?
- Did I output 1 line for pick?
- Did I NOT auto-download / auto-provide `compactness` + `refactor-loop` as downloads, and only fetch one of them if the picker picked it as winner for this task?
- If fetch failed, did I ask for paste instead of guessing?
- If task is editing this file, did I edit this file directly and NOT fetch picker?

If any answer is no, redo that step before acting.

## Maintenance

- Update the picker URL list in this file only when the user explicitly gives a new URL list. The list is exactly 3 URLs, nothing more. Do not guess a new URL, do not add a 4th URL.
- Do not edit this file to add / remove / rename a skill. Edit only to change how the sender handles `/rs` + flags `-c` / `-s` / `-help` / fetches / follows the picker. `/rs` + its flags are the only commands — do not add `/skills` commands here, picker has none separate.
- If picker keeps failing to fetch, check: is the URL still correct? Is the repo private? Is the branch `main` still correct? Ask user to confirm, do not guess.
- If a skill keeps failing to fetch, check picker's skill path vs actual repo path. Fix the skill path in the picker, not here, unless picker path is correct and repo path changed.
- Review this file when: picker URL changes, picker location changes (e.g. `skills/skill-picker.md` moves), or fetch fails twice in a row for the same reason.
