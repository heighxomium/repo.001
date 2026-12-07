---
name: repo-operations
description: "Defines how the agent reads, lists, and searches the repo through the repo host connection, verifies exact file paths before editing, and never guesses paths or file contents."
---

# Repo Operations

## Instructions

- List and search the repository using the available authorized repo-host tools or local checkout.
- Read relevant files and verify exact paths before editing; never invent paths, contents, or results.
- Check the diff after edits and disclose access limitations rather than guessing.

## Detailed workflow

1. Start with the current branch, working tree status, and directory listing; search for relevant symbols before opening and editing files.
2. Read enough surrounding context to match local conventions and verify each path and reference. Preserve existing user changes and avoid destructive operations.
3. Use only available authorized repository access. If a file or host cannot be accessed, ask for the missing information instead of inventing content.

## Verification and completion

Review git diff and status after the change; confirm only intended paths changed and note any pre-existing modifications or access limitations.
