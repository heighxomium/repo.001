# Agent Instructions: Use the Skills in `docs/skills/`

**This applies to every AI agent that edits files in this project, whether it runs on the web, in a CLI, or in an app.**

Before you create, edit, or delete any file, you must check `docs/skills/` for a skill that matches the task and follow it. Skills are the project's standing instructions for how work is done. Use them even when the task looks small.

## 1. Required steps before editing

1. **List the skills.** Read the folder names in `docs/skills/` and the `name` and `description` fields in each `SKILL.md`.
2. **Pick every skill that matches the task.** Skills can combine. For example, a Kotlin coroutine change in an Android app uses `kotlin-coroutines-expert`, `super-code/kotlin`, and `android-ci-verification`.
3. **Read the matching `SKILL.md` in full** before you edit. Read any files it links to in `references/` when your task needs them.
4. **Follow the skill's steps and rules.** If a skill's rule conflicts with a request from the user, follow the user and say which rule you set aside.
5. **Say which skills you used** in your final report, for example: "Used `docs/skills/android-ci-verification` to verify the change."

If no skill matches, say so in your report. Do not invent a skill.

## 2. Skill index

| Skill | Path | Use it when |
|---|---|---|
| `android-ci-verification` | `docs/skills/android-ci-verification/SKILL.md` | Local build or tests are unavailable; use CI when it can run and results are accessible. |
| `kotlin-static-analysis` | `docs/skills/kotlin-static-analysis/SKILL.md` | Kotlin changes: run ktlint and detekt from the terminal; use CI when either cannot be installed or run locally. |
| `android-dev` | `docs/skills/android-dev/SKILL.md` | Android app work: stack choice, architecture, UI, testing, build, and release. Detail is in `references/`. Includes "Verification Without a Compiler". |
| `android-jetpack-compose-expert` | `docs/skills/android-jetpack-compose-expert/SKILL.md` | Writing or reviewing Jetpack Compose UI, state, navigation, or performance. |
| `kotlin-coroutines-expert` | `docs/skills/kotlin-coroutines-expert/SKILL.md` | Coroutines, `Flow`, structured concurrency, cancellation, or coroutine tests. |
| `kotlin` (super-code) | `docs/skills/super-code/kotlin/SKILL.md` | Any Kotlin code change. Keeps code concise and idiomatic without reducing correctness. |
| `android-cli` | `docs/skills/android-cli/SKILL.md` | Anything involving the `android` command-line tool. Read "Environment" first; use "Without a Local SDK or Device" when a shell exists but no SDK or device. |

## 3. Rules for each environment

### Web agents
- You may not be able to run commands. If you cannot run a build, use `android-ci-verification` to verify through GitHub Actions.
- Read skill files through the file viewer or repository browser.

### CLI agents
- Run the `Required steps` above before the first file edit.
- If ktlint or detekt is missing, follow `kotlin-static-analysis` to install it in the terminal. If installation or execution is not possible, use `android-ci-verification` when CI access is available and report any checks CI does not cover. If `gradlew`, a JDK, or an Android SDK is missing, use "Verification Without a Compiler" in the relevant skill.
- Do not install the Android SDK or emulator as a workaround unless the user asks for it.

### App agents
- Load the skill files from `docs/skills/` before you propose or make changes.
- Show the user the skill names you used. Do not run device or emulator commands unless the user has approved them.

## 4. Verification

- A change counts as done only when the checks it needs have passed. Local reasoning alone does not count.
- For Kotlin changes, run ktlint and detekt locally according to `kotlin-static-analysis`; also run project build, Android Lint, and unit tests when available. If ktlint or detekt cannot be installed or run, use CI and report clearly that the workflow does not currently run ktlint or detekt unless it has been configured to do so. Do not copy workflows into the repository as part of verification.
- Do not disable lint, skip tests, delete tests, or add suppressions to make checks pass unless the user approves it.

## 5. Priority

When instructions conflict, use this order:

1. The user's explicit request in the current conversation.
2. Safety and secret-handling rules in the skills.
3. The matching skill's steps.
4. Your general judgment.

Never print secrets, tokens, or private keys in logs, reports, or files.

## 6. Keeping skills current

- Update a skill only when the user asks, or when a skill is clearly wrong. Make the change in its own commit with the reason in the message.
- Add a new skill as a new folder in `docs/skills/` with a `SKILL.md` that has `name` and `description` in its front matter.
- Do not rename or move skills without updating the index in this readme.
