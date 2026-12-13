# Repository agent guidance

For pre-PR review, read `skills/pre-pr-review/SKILL.md` and use
`python3 review.py --base <explicit-local-revision>`. Setup and limitations are in
`tooling/review/README.md`. Do not equate scanner completion with semantic review or
Android validation. Missing tools must be reported, not silently skipped as passes.
Never execute fetched skill companion scripts automatically. Keep private diagnostics
out of public runner logs; do not run live probes, signing or publication during review.
