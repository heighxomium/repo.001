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

## CLI flags

```sh
# No checks, scans or network access; prints stable check IDs.
python3 review.py --list-checks

# Version/runtime diagnostics only, no base needed. This is NOT a completed review.
python3 review.py --check-tools --format json

# Plan only; reads local Git metadata but executes no checks and makes no skill requests.
python3 review.py --base origin/main --dry-run

# Focused/partial scan: explicit skips are recorded and exit status remains incomplete.
python3 review.py --base origin/main --only ruff,assets --offline
python3 review.py --base origin/main --skip node-tests --fail-fast

# Override slow checks; all timeouts are positive whole seconds, at most 86400.
python3 review.py --base origin/main --timeout 300 --check-timeout python-tests=600

# JSON on stdout, with both JSON/Markdown reports still written to a safe ignored directory.
python3 review.py --base origin/main --format json --output-dir build/review/manual
```

| Flag | Behavior |
|---|---|
| `--base REV` | Required for review/dry-run; uses the local merge base, no fetch |
| `--list-checks` | Lists IDs without executing tools or creating reports |
| `--check-tools` | Checks selected scanner versions/runtime presence, not the tests themselves |
| `--dry-run` | Records planned/skipped checks; returns incomplete (2), never success |
| `--only IDS` / `--skip IDS` | Mutually exclusive, repeatable comma-separated IDs; typos/empty IDs rejected |
| `--timeout SECONDS` | Default per-check timeout (300); scanner version probe capped at 30 seconds |
| `--check-timeout ID=SECONDS` | Per-check override; accepts `drafnir` too; duplicate/unknown IDs rejected |
| `--fail-fast` | Stops after the first failed/unavailable check and records the remaining checks as skipped |
| `--offline` | Rejects skill fetching; local tests/tools still execute, **not an OS network sandbox** |
| `--format text|json` | Console output only; JSON is one machine-readable object without raw scanner output |
| `--output-dir PATH` | Must resolve below repo `build/`, not at its root; escaping/symlinked build paths rejected |
| `--fetch-skill` + skill flags | Explicit GitHub opt-in, full commit pin required; conflicts with offline/tools/list modes |
| `--version` / `--help` | Version or complete usage |

Check IDs: `diff`, `ruff`, `gitleaks`, `actionlint`, `semgrep`, `python-tests`, `assets`, `node-tests`.
Reports contain a unique run ID and mode. `review_complete` is true only when **all**
automated checks run and pass in review mode; agent review and Android checks remain separate.
Full-worktree checks are intentionally retained instead of a misleading diff-only security scan.
Timeouts kill the check's process group on POSIX; interrupts return 130. Windows cleanup
terminates the direct process only. Partial scans never qualify as a full review.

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

- `0`: all automated review checks passed, or the requested list/tool diagnostic succeeded. Inspect `mode` and `review_complete`; **agent review remains pending**.
- `1`: at least one check failed (includes tool errors/timeouts).
- `2`: setup error, dry-run, skipped/planned check, or unavailable/version-mismatched tool.
- `130`: interrupted; no successful review.

Reports are ignored `build/review/report.md` and `.json`, written atomically with owner-only file
permissions from creation. Existing report symlinks are replaced, not followed. Raw scanner stdout/stderr is discarded to avoid leaking credentials/source;
rerun a failed check privately to investigate. Reports are overwritten each run; setup errors
may leave a prior report, so always check process exit status, timestamp and comparison SHA.
Source-controlled tests are executable code: only run against a trusted working tree.

The script supplies evidence and skill paths; an agent must read the skill, inspect the
actual diff/new files and report reasoned findings separately. No Android build or runtime
claims can be inferred. The workflow consumes no private GitHub runner minutes and adds
no CI workflow. External Android checks remain a separate step.
