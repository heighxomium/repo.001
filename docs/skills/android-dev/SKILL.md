---
name: android-dev
description: "Production-grade Android app development guide covering native (Kotlin/Java), cross-platform (Flutter, RN, KMM), and hybrid architectures."
risk: safe
source: community
date_added: "2026-06-08"
---

# Android App Development Skill

## Detailed Guide

Read [the detailed guide](references/detailed-guide.md) before executing this skill. It retains the complete procedure and reference material. Treat its safety, prerequisites, and validation requirements as mandatory. For focused work, load the relevant sections; for end-to-end work, read the guide completely.

## Environment

Check what you can do before you start, and use the first tier that matches:

1. **Shell and repository (CLI agents):** Run ktlint and detekt in the terminal for Kotlin changes using `kotlin-static-analysis`. Run `./gradlew`, Android Lint, and unit tests when available; use `android-ci-verification` only for checks that cannot run locally.
2. **Repository access without a shell (web agents):** You can read and edit files, and may open pull requests. Verify through the PR's `agent.yml` run if you can read it. If you cannot, say that the build was not run.
3. **Chat only (app agents, or no file access):** Give stack and architecture advice from what the user tells you. Ask for the Gradle files, `libs.versions.toml`, or error output before you write project-specific code. Do not claim that a build or device run happened.

## When to Use This Skill

- Use when deciding on a tech stack (see §1 Stack Selection)
- Use when setting up project architecture (see §2 Architecture)
- Use when designing UI, screens, or a design system (see §3 UI & Design)
- Use when ensuring code quality, patterns, or APIs (see Best Practices)
- Use when implementing error handling or debugging crashes (see §5 Error Handling)
- Use when planning testing strategy (see §6 Testing)
- Use when configuring build, CI/CD, or release pipelines (see §7 Build & Release)
- Use when optimizing performance or memory (see §8 Performance)
- Use when debugging or fixing bugs (see §9 Debugging)
- Use when following the full development roadmap (see §10 Development Roadmap)
- Use when needing deep reference for a stack (see `references/` directory)

---

## Verification Without a Compiler

Use this mode when Gradle, the Kotlin compiler, Android SDK, or emulator is unavailable. For Kotlin style and static analysis, first try the terminal workflow in `kotlin-static-analysis`. Use `android-ci-verification` only for checks actually provided by an authorized CI run; report checks that did not run.

1. **Use CI for unavailable checks when it is available.** Inspect the workflow and run logs for the current commit. CI only verifies configured checks; this repository workflow currently runs Android build, Android Lint, and unit tests, not ktlint or detekt.
2. **Choose verifiable options.** When a decision is open, prefer options CI can check without a device:
   - Logic in plain Kotlin or ViewModels with JVM unit tests.
   - Compose screenshot tests on the JVM (Paparazzi or Roborazzi) if the project already uses them.
   - Instrumented tests only when `ENABLE_INSTRUMENTED_TESTS` is enabled in the repository.
3. **Keep the Gradle setup stable.** Do not change the AGP, Kotlin, or JDK version as part of a feature change. Upgrades get their own PR and their own CI run. If the workflow JDK does not match the project, report it.
4. **Keep the build-facing diff small.** Each change to `build.gradle.kts`, `settings.gradle.kts`, or `libs.versions.toml` is a separate commit with the reason in the PR body.
5. **Read failures from artifacts.** The step summary lists compiler errors and failed tasks. The `android-reports-*` artifact has `build.log`, test results, and Android Lint reports.
6. **Report gaps.** State whether ktlint and detekt ran locally or in CI. Do not disable checks, delete tests, or add suppressions to get a green run.

## Limitations

- This skill is scoped to Android and Android-adjacent delivery paths; it does not cover iOS-only architecture, App Store release operations, or Apple platform UI guidance.
- Version numbers, Play Console policy thresholds, and recommended libraries can change; verify release-critical details against current Android, Google Play, and library documentation before shipping.
- Code snippets are architecture patterns, not complete applications; adapt package names, dependency versions, permissions, privacy disclosures, and security controls to the actual project.
- The guidance does not replace device QA, accessibility review, security review, legal/privacy review, or store compliance checks for a production release.
