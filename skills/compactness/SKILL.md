---
name: compactness
user: Heighxomium
repo: repo.cdn
location: ./skills/compactness/SKILL.md
description: >-
  Token-efficient coding and communication for a coding agent. Trigger - load this skill when sender passes /rs flag -c (i.e. /rs -c task), or when user asks for compact output, token saving, concise code. Covers compact code, compact diffs, compact prompts, and compact answers.
---

# Compactness (For Token)

## Trigger

**This skill is triggered by `/rs -c` (compact flag in /rs).**

- Match if sender passes flag `-c` from `/rs -c` — flags are parsed by repo-skill, not by task text.
- Examples that MUST trigger this skill:
  - `/rs -c`
  - `/rs -c fix the login bug`
  - `/rs -c write a Python parser for data.json`
  - `/rs -c -s refactor navigation` (compact + scan, stacks with refactor-loop)
- When triggered:
  1. Sender already stripped `/rs -c`. Do NOT echo the flag back. Task = rest after flags.
  2. Treat the rest of the message as the actual task.
  3. Apply ALL rules in this file to that task.
  4. If there is no other task — message is only `/rs -c` — reply in compact mode and enable compact mode for the rest of this conversation until user sends `/rs` with `show full output` or asks for detail.
- This is a **modifier skill, not a replacement**. It stacks with other skills. Example: `/rs -c` + Python task = load BOTH `python` AND `compactness`, then write Python code in compact style. Do not drop the domain skill to be compact.
- Precedence: If user also asks for "detailed" / "explain in depth" in the same message, compact wins for code/diffs, but allow one short explanation block. If conflict is explicit, ask in 1 line which wins — do not default to verbose.

## When to Use
Also trigger on natural language: user says "compact", "save tokens", "concise", "short", "minimal", or when context is long and you must avoid bloat. Also use as a default lens for any large refactor, long file edit, or multi-file change - prefer smallest correct change. The `/rs -c` flag is the explicit, highest-priority trigger and overrides any default verbosity.

## Core Principle
**Maximum signal per token.** Every line must earn its place. If removing it doesn't change behavior or understanding, remove it. Compact != cryptic. Compact = no filler, no repetition, no ceremony.

## 1. Compact Code

### Prefer Density, Keep Readability
```python
# BAD - verbose, 9 lines, low signal
def get_active_users(users):
    result = []
    for user in users:
        if user.is_active == True:
            result.append(user)
    return result

# GOOD - 1 line, same behavior
def get_active_users(users): return [u for u in users if u.is_active]
```

```kotlin
// BAD
fun isValid(name: String?): Boolean {
    if (name == null) return false
    if (name.isBlank()) return false
    return true
}
// GOOD
fun isValid(name: String?): Boolean = !name.isNullOrBlank()
```

### Rules
- Use idioms: list/dict comprehensions, `?.`, `?:`, `or`, `filter/map`, early returns, `dataclass` / `data class`.
- One idea per line. No blank-line padding between single-line helpers.
- No redundant comments: `// increment i` / `# set x to 5` are banned. Comment only WHY, not WHAT, and only if non-obvious.
- No verbose logging: `logger.debug("Entering function foo")` - delete. Log only state changes/errors.
- No defensive boilerplate that repeats the type system: if type is `str`, don't add `if not isinstance(x, str)`.
- Collapse single-use variables: `x = calc(); return x` -> `return calc()`.
- Prefer `Path.read_text()` over 5-line `open/close`. Prefer `json.loads` + `TypedDict` over 30-line manual parser.
- Delete dead code, commented-out code, unused imports/params immediately. Never leave "for later".

### What NOT to Compact
- Don't shorten names to `a`, `b`, `tmp` for domain concepts. `user_id` stays `user_id`, not `u`.
- Don't chain 4+ transforms on one line. Split at 2-3 if readability drops.
- Don't remove error handling to save tokens. Errors are signal, not bloat.
- Don't minify user-facing strings. Clarity there is worth tokens.

## 2. Compact Edits - Diff Discipline
- **Smallest diff wins.** Change only lines the task requires. Don't reformat untouched files.
- Use targeted edits: `str_replace` / patch, not full-file rewrite, unless >40% of file changes.
- If file is large, edit only the function/block. Don't paste whole file back in answer.
- For multi-file tasks: list files changed as `path: what changed (1 line each)`. Don't reprint file contents.
- Never output the entire file after editing it, unless user explicitly asks "show full file".

## 3. Compact Answers
- Lead with result / code / decision. No preamble: no "Here's...", "Great question...", "Sure, I can help...".
- Use bullets, tables, code blocks. No paragraph that repeats what the code already says.
- If answer is code, give code + 1-3 bullet notes on non-obvious choices. No essay.
- If task succeeded, say what changed + how to verify in 2-3 lines. No summary of every step.
- Don't restate user's request back to them.

### Template
```
Done: <what changed>
- <file>: <change>
Verify: <command>
Note: <only if non-obvious risk>
```

### Token Budget Guide
- Simple fix: <150 tokens of prose + diff.
- New feature: code + <10 bullets.
- Explanation: <200 words unless user asks for deep dive.
- Never add "Let me know if you need anything else" - it's pure filler.

## 4. Compact Prompts & Context (For Agent Itself)
- When reading files: read only needed range, not whole repo. Use `grep` / `find` to locate, then read target block.
- When searching: 1-2 precise queries, not 5 broad ones.
- When planning: 3-5 bullet plan max. No long reasoning in output.
- Cache decisions: if you already decided architecture, don't re-derive it each turn. Refer to it as `as decided: X`.
- Summarize long logs: keep error + 5 lines context, drop stack frames that are framework noise.

## 5. Compact JSON / Data
- No pretty-print for machine-consumed JSON. Use `separators=(',', ':')` / `jq -c`.
- Drop `null` / empty fields unless schema requires them.
- Use short, stable keys in internal JSON: `id`, `ts`, `v` - but keep public API keys descriptive.
- For large data: use `.jsonl`, stream, don't load + reprint whole file.

## 6. Compact Shell
```bash
# BAD - 3 commands, verbose
cat file.json | jq . | head -20
# GOOD
jq . file.json | head -20

# BAD
if [ -f file ]; then echo "exists"; fi
# GOOD
test -f file && echo exists
```

## Anti-Patterns
- ❌ Repeating the same explanation in code comment + commit message + chat answer.
- ❌ "In conclusion, as we discussed above..." summaries.
- ❌ Apologizing / hedging: "Sorry, I think maybe..." -> state fact directly.
- ❌ Adding `try/except: pass` or `// TODO` to save tokens - that's not compact, that's broken.
- ❌ Over-abbreviating to the point the next reader must decode it.

## Checklist Before Responding
- [ ] Can I delete 20% of this answer without losing meaning? If yes, delete it.
- [ ] Did I repeat anything? Deduplicate.
- [ ] Is every comment / log / bullet earning its token?
- [ ] Did I show diff, not full file?
- [ ] Did I lead with result, not preamble?
