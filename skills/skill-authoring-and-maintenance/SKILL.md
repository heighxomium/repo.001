---
name: skill-authoring-and-maintenance
description: Defines how to design, validate, evolve, and retire focused SKILL.md instructions that are discoverable, actionable, testable, and honest about repository and tool constraints.
---

# Skill Authoring and Maintenance

## Purpose

A skill is an operational contract for an agent, not a topic summary. It should help an agent decide whether the skill applies, act in a bounded way, and prove what it did. A good skill is specific enough to prevent common mistakes, flexible enough to inspect the current repository, and small enough to load when needed.

## When to use

- Use when creating a new skill, expanding a shallow skill, correcting a skill that routes incorrectly, or retiring stale guidance.
- Use when repository policy, tool availability, architecture, branch rules, CI behavior, or security constraints change.
- Use when two skills overlap, contradict each other, or repeatedly produce the wrong implementation behavior.

**Example prompt:** “Make the data-modeling skill robust enough to cover malformed payloads, migration, and last-known-good fallback.”

**Do not use when:** the user wants an ordinary feature/code change and no skill text or routing behavior needs to change; use the domain skill instead.

## Skill contract

Every discoverable skill lives at `skills/<lowercase-kebab-name>/SKILL.md` and starts with YAML frontmatter:

```yaml
---
name: exact-folder-name
description: One specific sentence describing what the skill does and when to use it.
---
```

Required properties:

- `name` matches the containing folder exactly. Do not use a display alias as the filesystem name.
- `description` names the action/domain and its trigger. Avoid phrases such as “helps with code” or “general best practices.”
- A `#` title matches the skill’s purpose.
- A `## When to use` section contains at least two concrete triggers, one example prompt, and a `Do not use when` boundary.
- Instructions are self-contained enough that an agent can follow them after loading only this file.
- A verification section defines evidence, not just an aspiration to “test it.”

The picker discovers skills from the filesystem. Do not maintain a second hardcoded catalog in this file or another README. A new folder is available on the next discovery pass if it satisfies the contract.

## Scope rules

1. **One responsibility:** a skill may coordinate a workflow, but it must have one primary outcome. Split unrelated domains instead of making a universal checklist.
2. **Explicit boundaries:** say what the skill does not cover and name the more appropriate neighboring skill when useful.
3. **Repository-aware, not repository-blind:** refer to verified paths, commands, and conventions when they are stable here, but instruct the agent to inspect current source/docs before relying on them.
4. **Tool-honest:** never require an unavailable connector, runner, browser, credential, or external host. Describe the fallback when access is unavailable.
5. **Evidence-driven:** every important claim has an observable verification step, a named limitation, or an explicit “not verified” result.
6. **Safety-first:** forbid secrets, destructive guessing, bypasses, fabricated content, and silent scope expansion.
7. **Composable:** a skill may state which supporting skill is relevant, but should not copy every rule from it or create contradictory requirements.

## Authoring workflow

### 1. Establish the need

Before writing, inspect `skills/` and answer:

- Which existing skill is closest, and why is it insufficient?
- Is this a new responsibility, a narrower specialization, or a routing correction?
- What real failure or repeated ambiguity will the new guidance prevent?
- What is explicitly out of scope?

Do not create a skill solely because a keyword is missing from a description. Improve the existing skill when the responsibility is the same. If two skills claim the same trigger, make one narrower or define a clear orchestrator/secondary relationship.

### 2. Gather current evidence

Read the relevant source, docs, tests, workflows, and repository policy before writing repository-specific instructions. For this project, start with:

- `docs/main/readme.md` and the relevant page under `docs/main/` for current behavior.
- `docs/temp/` only for history, backlog, or superseded decisions; never cite it as current truth without saying so.
- `app/src/main/java/com/mlbb/plus/`, `app/src/main/assets/`, `app/src/main/res/`, `scripts/`, and `.github/workflows/release.yml` for implementation and CI boundaries.
- Existing neighboring skills for terminology and responsibility boundaries.

Record the evidence date/commit when guidance depends on a version, workflow, API, or count. Do not encode a stale count or assumed path just because it appeared in an older document.

### 3. Define the skill contract

Write these decisions before prose:

| Field | Required answer |
|---|---|
| User signals | Which phrases/tasks activate it? |
| Deliverable | What will the agent produce or change? |
| Scope in | Which files/domains/states are covered? |
| Scope out | What must remain with another skill? |
| Invariants | What must never be violated? |
| Inputs | What must be inspected before editing? |
| Workflow | What ordered decisions/actions are required? |
| Verification | What proves each acceptance condition? |
| Recovery | What happens on missing access, failure, ambiguity, or rollback? |
| Report | What facts must be returned to the user? |

A skill that cannot answer these questions is not ready to publish.

### 4. Write actionable instructions

Use imperative, testable language:

- Prefer “Read the current route table, map every card id to a destination, and test the back stack” over “Use good navigation.”
- Prefer “Keep the last valid generation active when validation fails” over “Handle errors gracefully.”
- Name the evidence boundary: local test, asset validator, runner job, device check, review, or unavailable.
- Make decisions conditional on inspected repository state. Avoid requiring a framework that the repository does not use merely because it is popular.
- Explain the safe fallback when the ideal tool or external source cannot be accessed.

A robust skill generally contains:

1. Purpose and activation boundary.
2. Operating context and source-of-truth rules.
3. Non-negotiable invariants.
4. Inputs/preflight inspection.
5. Ordered workflow with decision points.
6. A small decision table for common cases.
7. Verification checklist and failure recovery.
8. Completion report fields.
9. Anti-patterns and at least one concrete example.

### 5. Review for overlap and contradiction

Compare the new/changed skill with adjacent skills. Check especially for conflicts about:

- current branch versus creating a branch;
- local checks versus runner authority;
- exact-copy assets versus restyling;
- generated files versus hand edits;
- current docs versus historical docs;
- secrets/private data versus convenient URLs;
- “always ask” versus “proceed with a safe default”; and
- architecture patterns that the current repository does not actually use.

When an orchestrator delegates to other skills, it should state the delegation and define which rule wins if guidance conflicts. Do not silently duplicate the entire catalog.

## Quality rubric

Score the skill before merging it:

| Area | Pass condition |
|---|---|
| Discovery | Valid frontmatter, exact name, clear description, and exact `When to use` section |
| Specificity | At least two concrete triggers, one example, and one non-example |
| Safety | Secrets, privacy, destructive edits, blocked access, and uncertainty have boundaries |
| Actionability | A new agent can follow ordered steps without guessing paths or ownership |
| Verification | Each important outcome has a test/review/runner/manual evidence path |
| Recovery | Failures, rollback, partial work, and unavailable tools have next actions |
| Composition | Scope does not duplicate or contradict neighboring skills |
| Freshness | Commands, paths, policy, and architecture match current repository evidence |
| Maintainability | No user-specific secrets, stale counts, long copied docs, or unexplained exceptions |

A vague or incomplete skill may remain on disk for a draft, but mark it low-confidence or place it in a disabled `_drafts` folder so the picker will not treat it as production guidance.

## Validation procedure

Run this inspection before considering a skill change complete:

1. List `skills/` from the filesystem and verify every intended skill path exists.
2. Parse frontmatter and check `name`/folder equality and a non-empty one-sentence description.
3. Check for `## When to use` or an explicitly supported equivalent, plus an example and non-example.
4. Check that the file has workflow, verification, failure/recovery, and anti-pattern guidance.
5. Search for absolute machine paths, credentials, private URLs, unsupported commands, stale skill names, and contradictory trigger syntax.
6. Read the full diff and verify only intended skill files changed.
7. Exercise the picker conceptually with: an exact match, a neighboring-domain request, an ambiguous request, a planning-only request, and a request that must proceed without a skill.

Useful repository checks are plain shell/Markdown inspection; do not add a parser dependency merely to validate prose. If an automated validator exists, use it, but do not call a green parser result proof that the instructions are semantically correct.

## Verification checklist

- [ ] Frontmatter parses, `name` matches the containing folder, and the description is specific.
- [ ] `When to use` has concrete triggers, an example, and an explicit non-example.
- [ ] Workflow, decision boundaries, verification evidence, recovery, and anti-patterns are present.
- [ ] Repository paths, commands, branch/runner/tool assumptions, and neighboring-skill references were checked against the current tree.
- [ ] No secrets, private data, stale user-specific facts, unsupported capabilities, or contradictory trigger syntax were introduced.
- [ ] The full diff contains only intentional skill/documentation changes.

## Failure modes and recovery

- **Wrong routing:** narrow or expand the description and activation examples, then test against both a matching and neighboring prompt.
- **Stale path/command:** verify it against the current tree/workflow, update the skill and linked current doc, and record any migration note.
- **Contradictory skills:** compare responsibilities, choose the stricter safety rule, and make primary/secondary ownership explicit.
- **Missing tool/access:** replace the impossible instruction with a safe local/runner fallback and label the evidence limitation.
- **Overlong generic prose:** keep the concrete decision table, workflow, and verification; delete repetition instead of adding more slogans.
- **Unsafe guidance:** stop publication, remove secret/destructive/bypass instructions, and review the full diff before continuing.

## Versioning and maintenance

Update a skill in the same change as a workflow/policy change when the skill would otherwise direct an agent incorrectly. Keep current-build facts synchronized with `docs/main/`; put rationale/history in `docs/temp/` or the commit/PR, not in a permanently stale instruction.

When a path, command, tool, or policy changes:

1. Find all skills and docs that mention it.
2. Verify the replacement against source/workflow.
3. Update the narrowest canonical guidance.
4. Re-run the discovery/quality checks.
5. Record the impact and any migration for agents using an older skill version.

Retire a skill when its responsibility is absorbed or the workflow no longer exists. Prefer a disabled `_archive`/`_drafts` directory during a staged migration; do not leave a misleading skill active. If renaming, update folder and frontmatter together and search for old references.

## Anti-pattern examples

Bad:

- A description says “handles Android stuff,” with no trigger or output.
- A skill says “run CI” but does not name which workflow, revision, terminal states, or what to do if CI is unavailable.
- A data skill silently changes `org.json` to Room/kotlinx.serialization because the author assumed a different app architecture.
- An asset skill redraws a supplied icon when the request did not authorize a restyle.
- A private-repo skill puts a PAT in a raw URL for convenience.

Good:

- A data skill names the producer, validator, consumer, last-known-good generation, malformed fixtures, and atomic install check.
- A UI skill names loading/empty/error states, semantics, preview states, and the exact navigation contract it protects.
- A CI skill distinguishes completed green, skipped, queued, failed, and unavailable checks for the exact commit.

## Do not do

- Do not edit a picker catalog to register a normal new skill; discovery is filesystem-based.
- Do not write a skill that requires an unverified URL, secret, app connection, or platform guarantee.
- Do not copy an entire neighboring skill to appear comprehensive; define ownership and link the boundary.
- Do not make every task require a full-repository scan, branch change, PR, or commit when the user did not ask for it.
- Do not report a skill as robust solely because it is long. Specific decisions, evidence, and recovery are the quality bar.
