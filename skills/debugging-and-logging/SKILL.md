---
name: debugging-and-logging
description: "Uses structured logging and crash reporting, reads runner logs to map errors back to files and lines, and removes debug logs and test keys before release."
---

# Debugging And Logging

## Instructions

- Reproduce the issue and use runner output, stack traces, and source paths to identify the root cause.
- Log structured, actionable context without secrets or personal data; configure crash reporting according to privacy policy and consent.
- Remove temporary debug logs and test credentials before release; report what was actually verified.

## Detailed workflow

1. Capture reproduction steps, expected versus actual behavior, environment, and relevant timestamps without collecting unnecessary personal data.
2. Trace the failure from runner output or crash stack to exact repository paths; distinguish root cause from downstream symptoms and validate a minimal fix.
3. Use structured log levels and redaction; never print tokens, full private payloads, or sensitive identifiers. Remove temporary diagnostics and test credentials when done.

## Verification and completion

Add a regression test where practical and rerun the relevant checks. Report evidence, confirmed cause, fix, and any remaining uncertainty.
