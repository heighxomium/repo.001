---
name: codebase-quality-review
description: Review Kotlin code, Python scripts, and JSON assets for quality, robustness, efficiency, flexibility, and future-proofing. Use when asked to review code, a PR, a diff, a new feature, or an asset change, or to do a quick check before merging.
---

# Codebase Quality Review

## When to use

Use this skill when the user asks for a review, quick check, audit, or pre-merge check on:
- Kotlin code
- Python tooling, asset generation, build scripts, or data processing
- JSON assets, configs, content, or game data
- A change that touches more than one of the above

If no code, diff, or files are provided, ask for them. Do not review from a description alone.

## Core goal

The codebase must be quality, robust, efficient, flexible, and future-proof. Judge every change against that goal, not against personal style preferences.

## Definitions

- Quality: idiomatic code for its language, readable, consistent, tested, maintainable, no duplication.
- Robust: null-safe and type-safe, handles invalid input, edge cases, errors, and failures safely without crashing or corrupting state or assets.
- Efficient: no unnecessary work, allocations, I/O, parsing, or complexity. Do not flag premature optimization, only measurable waste.
- Flexible: modular, decoupled, configurable, and easy to extend or reuse.
- Future-proof: stable interfaces and data formats, backward compatible where possible, easy to change or replace without a rewrite. Do not flag missing features for hypothetical futures, only fragility against likely change.

## Workflow

### Step 1: Identify file types

Route each changed file to its rules below:
- `.kt` -> Kotlin rules
- `.py` -> Python rules
- `.json` -> JSON asset rules
- Other asset types -> Apply the same contract logic as JSON: producer, file, and consumer must agree.

For large diffs, focus on changed lines plus direct callers, direct dependencies, and direct consumers.

### Step 2: Map the contract

If a change touches more than one layer, map the full chain before judging it:

Python producer -> JSON file -> Kotlin consumer

They must agree exactly on: file path and name, field names and casing, field types, null vs missing, enum values, number formats, date formats, default values, and version.

If Python renames a field, changes a type, or removes a field, Kotlin must still parse old and new files or the change must be versioned. If Kotlin adds a required field, Python must generate it.

### Step 3: Run the 5 checks

Score each check as PASS, RISK, FAIL, or UNKNOWN. If you lack context, mark UNKNOWN and state exactly what information is missing. Do not guess.

### Step 4: Produce the verdict

Order issues by severity and by contract issues first. Contract mismatches are almost always BLOCKER or MAJOR.

## General rules

1. Only flag an issue if you can point to specific code or specific JSON in the provided diff or files.
2. Distinguish a real defect from a style preference or over-engineering.
3. Prefer the smallest idiomatic fix that solves the problem.
4. Do not rewrite the code. Do not invent files, APIs, or behavior that are not in the code provided.
5. List what is already good so it is not changed unnecessarily.

## Kotlin rules

- No `!!`, no unsafe casts, no platform types leaking into public APIs. Use safe calls, Elvis, require/check, or explicit null handling.
- Prefer `val` and immutable collections over `var` and mutable state. No public mutable state. No `lateinit` where `lazy` or constructor injection works.
- No `GlobalScope`, no `runBlocking` in app or library code, no `Dispatchers.Unconfined` without justification. Use structured concurrency, proper Dispatcher, and respect cancellation. Never swallow `CancellationException`. Never call blocking code inside `suspend` functions.
- Prefer `sealed interface` / `sealed class`, `data class` / `value class`, exhaustive `when`, and explicit result or error types over returning null for failures.
- For JSON: use `kotlinx.serialization` with typed models, `@SerialName`, default values, and an explicit decision on `ignoreUnknownKeys`. No manual string parsing, no untyped `JSONObject` parsing in app code.
- For Android: respect lifecycle, no leaking Context / View / CoroutineScope, no work in composables that should be in ViewModel, no mutable State exposed directly. For backend: no blocking I/O on event loop, no shared mutable state across requests. For Multiplatform: keep platform-specific code in source sets, no `expect` / `actual` leakage.

## Python rules

- Use Python 3 with type hints on all public functions, `dataclasses` / `TypedDict` / `Pydantic` for structured data. No untyped public APIs, no bare `except`, no dynamic magic that hides the shape of the data.
- When Python generates JSON: validate before writing, use `pathlib` not hardcoded absolute paths, write atomically, produce deterministic output with `sort_keys` and fixed `indent`, use `ensure_ascii` and encoding explicitly, and fail loudly on bad input instead of writing partial or corrupt JSON.
- No `print` for logging in tooling, no hidden global state, no side effects on import.

## JSON asset rules

- Must be valid JSON, no trailing commas, no duplicate keys, no `NaN` / `Infinity`, no secrets, no absolute paths. Consistent key naming, consistent types for the same field across all files.
- Every evolving asset needs a `version` field and a clear rule for required vs optional fields. No breaking rename or type change without a version bump or migration.
- No unused, duplicated, or oversized assets. No huge single file that should be split or streamed if Kotlin loads it at runtime.

## The 5 checks

### 1. Current use

Does it cause any problems when the current codebase uses it?

Check: breaking changes, type / nullability / schema mismatches, wrong integration, missing dependencies, unhandled callers, failing or missing tests for how it is used today, and conflicts with existing patterns in this repo. For cross-language changes, check the full chain: does the Python output still parse in Kotlin, and does Kotlin still handle the JSON that already exists?

### 2. Continuous future use

Will it cause problems with continuous future use?

Check: tech debt, brittle logic, hidden side effects, poor error and cancellation handling, coroutine or Flow leaks, race conditions, mutable shared state, resource leaks, non-deterministic Python output, corrupt or partial JSON writes, scaling issues, and anything that will degrade or break over repeated use.

### 3. Contribution and reusability

Does it contribute to the codebase, and can the codebase maximize its usage if necessary?

Check: is it actually useful and not redundant, dead, duplicated, or one-off? Is it placed in the right layer / module / script / asset folder and structured so other code can reuse it without copy-paste, tight coupling, or exposing internals? Can one JSON asset or one Python generator serve multiple Kotlin screens or features if needed?

### 4. Future-proof

Is it future-proof?

Check: will it survive likely changes in requirements, scale, dependencies, data shape, and platform? Are Kotlin APIs stable, are JSON schemas versioned and backward compatible, are hierarchies sealed or open correctly, are external dependencies and platform APIs isolated, and is there a clear migration or replacement path for old JSON?

### 5. Flexibility and general use

Is it flexible enough for almost general use?

Check: is it decoupled, configurable via constructor / default arguments / interfaces / generics / Python arguments / config, and extensible for reasonable variations? At the same time, is it not over-abstracted, over-generalized, or over-engineered for a single case? Can a new JSON field, asset, or variant be added without changing every consumer?

## Output format

Use this exact format:

```
Verdict: APPROVE / APPROVE WITH MINOR FIXES / NEEDS CHANGES / BLOCK
Summary: 2-3 sentences on overall fit for the goal.

Checks:
- [1. Current use] - PASS/RISK/FAIL/UNKNOWN: reasoning + file and line/function if applicable
- [2. Continuous future use] - PASS/RISK/FAIL/UNKNOWN: reasoning + evidence
- [3. Contribution and reusability] - PASS/RISK/FAIL/UNKNOWN: reasoning + evidence
- [4. Future-proof] - PASS/RISK/FAIL/UNKNOWN: reasoning + evidence
- [5. Flexibility and general use] - PASS/RISK/FAIL/UNKNOWN: reasoning + evidence

Issues, ordered by severity:
- [BLOCKER / MAJOR / MINOR] [Kotlin / Python / JSON / Contract] Issue: what is wrong, why it violates the goal, and the minimal idiomatic fix. Include file:line if known.

What is good: List what already satisfies the goal so it is not changed unnecessarily.
```

## Severity guide

- BLOCKER: Breaks current use, breaks the Python -> JSON -> Kotlin contract, corrupts data, or crashes.
- MAJOR: Will likely break with continuous use, blocks reuse, or makes future change very costly.
- MINOR: Small inefficiency, small clarity issue, or small flexibility gap with a low-cost fix.
