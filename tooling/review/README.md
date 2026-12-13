# Local review CLI + skill

From the repo root (or invoke the absolute `review.py` path from elsewhere):

```sh
python3 review.py --base origin/main
```

The base must already exist locally. No fetch, branch switch, commit, push or GitHub
Actions dispatch occurs. The script checks whitespace against the merge base and runs
full-working-tree scanners, offline Python tests, asset validation and Node Edge Function
tests. It includes eligible untracked files in scanner scope; whitespace checks cover
tracked changes only. It does not scan all Git history or ignored files. It never runs
Gradle, probes, publishers or downloaded skill scripts. No hosted LLM is invoked.

## Explicit installation

Install tools yourself in an isolated environment and activate it before running:

```sh
python3 -m venv .venv
. .venv/bin/activate
python3 -m pip install -r tooling/review/requirements.txt
```

This explicit setup downloads packages and optional Drafnir; the launcher never installs
anything. Pins fix top-level versions, not a fully hashed transitive supply chain.
Gitleaks and actionlint are separate native tools. Install their verified official releases
at the exact versions in `versions.json` and put them on PATH. Do not pipe a remote install
script into a shell. Review tool updates before changing pins. Versions are checked at run
time; absent or mismatched scanners make the report incomplete. actionlint runs without
optional shellcheck/pyflakes integration; Ruff covers Python separately. Semgrep uses only
the checked-in starter rules with metrics/version checks disabled, not registry/hosted rules.
Its coverage is deliberately narrow and is not equivalent to CodeRabbit or a complete audit.
Gitleaks uses its built-in defaults plus local exclusions, not a credential-validity check.

## Drafnir combo

The default skill is the checked-in `skills/pre-pr-review/SKILL.md`, so normal review
needs neither GitHub access nor Drafnir. For a reviewed external skill, explicitly opt in:

```sh
python3 review.py --base origin/main --fetch-skill \
  --skill-source https://github.com/OWNER/REPOSITORY \
  --skill-ref FULL_40_CHARACTER_COMMIT_SHA \
  --skill-name pre-pr-review
```

Replace the placeholders with a real approved source/commit containing that skill.
Drafnir is installed from a fixed commit in requirements.txt; its dependencies are minimal.
Fetched skills use a fresh ignored `build/review/skills/` directory. The script checks the
returned commit/path and records the skill hash in JSON. **Fetching is not approval**:
read/review the external skill before following it. Companion files are never executed.
GitHub credentials may be used by Drafnir for the explicitly selected source; no tokens
are passed on the command line or written to reports. No project code is uploaded by this
fetch step. Directory safety still depends on the installed, reviewed Drafnir version.

## Results

- `0`: automated local checks passed; **agent review still pending**.
- `1`: at least one check failed (includes tool errors/timeouts).
- `2`: setup error or one or more checks unavailable/version-mismatched.

Reports are ignored `build/review/report.md` and `.json`, written with owner-only file
permissions. Raw scanner stdout/stderr is discarded to avoid leaking credentials/source;
rerun a failed check privately to investigate. Reports are overwritten each run; setup errors
may leave a prior report, so always check process exit status, timestamp and comparison SHA.
Source-controlled tests are executable code: only run against a trusted working tree.

The script supplies evidence and skill paths; an agent must read the skill, inspect the
actual diff/new files and report reasoned findings separately. No Android build or runtime
claims can be inferred. The workflow consumes no private GitHub runner minutes and adds
no CI workflow. External Android checks remain a separate step.
