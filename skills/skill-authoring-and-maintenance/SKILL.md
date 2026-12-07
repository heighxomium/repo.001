---
name: skill-authoring-and-maintenance
description: "Defines how to write and maintain skills: short, specific, testable, one responsibility per skill, and updated when workflow changes."
---

# Skill Authoring And Maintenance

## Instructions

- Write one focused skill per directory with a SKILL.md file and YAML frontmatter containing name and description.
- Make descriptions state what the skill does and when to use it; use short, specific, testable instructions.
- Review skills when workflows change, remove stale assumptions, and validate names, frontmatter, and archive paths.

## Detailed workflow

1. Give each skill a lowercase hyphenated directory and matching frontmatter name; make the description concise and explicit about when the skill applies.
2. Write actionable, self-contained instructions that define scope, workflow, safety boundaries, and verification. Avoid overlap that creates contradictory requirements or claims of capabilities not available.
3. Update the skill when repository policy or platform behavior changes; preserve source provenance when relevant and avoid embedding secrets or user-specific data.

## Verification and completion

Validate YAML frontmatter and archive paths, inspect every skill for specificity and testable outcomes, and test installation or extraction into the target agent’s skill directory.
