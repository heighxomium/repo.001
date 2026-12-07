---
name: dependency-and-gradle-management
description: "Manages the version catalog, Gradle plugins, and dependency updates, and uses the in-repo catalog and runner logs instead of fetching docs from non-allowlisted sites."
---

# Dependency And Gradle Management

## Instructions

- Inspect the existing Gradle files, wrapper, and version catalog before changing versions or plugins.
- Prefer compatible, maintained versions and minimal coordinated updates; check lockfiles and repository policy.
- Use available in-repo documentation and runner output when external documentation is blocked; verify with CI.

## Detailed workflow

1. Inspect the wrapper, plugin versions, version catalog, module declarations, repositories, and dependency constraints before proposing changes.
2. Update the smallest compatible set; consider SDK and Kotlin compatibility, transitive dependencies, dependency verification, and existing lockfiles.
3. Consult in-repo materials and authorized runner logs if external docs are unavailable. Avoid speculative versions, unreviewed repositories, and broad upgrades unrelated to the task.

## Verification and completion

Run dependency resolution and relevant build, lint, and test tasks on the runner; inspect failures and record exact versions and unverified compatibility.
