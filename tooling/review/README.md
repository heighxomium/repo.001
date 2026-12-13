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
| `--offline` | Forbids native tool downloads and Drafnir fetching; local tools/tests still run, **not an OS network sandbox** |
| `--format text|json` | Console output only; JSON is one machine-readable object without raw scanner output |
| `--output-dir PATH` | Must resolve below repo `build/`, not at its root; escaping/symlinked build paths rejected |
| `--fetch-skill` + skill flags | Auto-install/reuse pinned Drafnir, fetch external skill; conflicts with offline/tools/list modes |
| `--add-source URL` | Register a full-commit-pinned source using Drafnir |
| `--list-skills` | List registered source skills using Drafnir; cached/offline listing supported |
| `--get-skill NAME` | Fetch a skill for inspection using explicit source and commit |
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

This explicit setup downloads scanner packages. Drafnir operations automatically install
the approved Drafnir commit in a separate managed environment; missing Gitleaks/actionlint are also bootstrapped from verified native release archives during scans. Pins fix top-level versions, not a fully hashed transitive supply chain.
Gitleaks and actionlint are separate native tools. If absent from PATH during a selected
scan, the script automatically downloads their official pinned archives, verifies the
checked-in SHA-256 and installs only the executable into `.tooling/review/native/`.
No shell installer, elevated permission, or system-tool replacement is used. Existing PATH
tools remain trusted local tools and are version-checked, not archive-checksummed.
Review version and checksum updates together before changing pins. Unsupported platforms,
blocked downloads, checksum errors and incompatible tools make the report incomplete. actionlint runs without
optional shellcheck/pyflakes integration; Ruff covers Python separately. Semgrep uses only
the checked-in starter rules with metrics/version checks disabled, not registry/hosted rules.
Its coverage is deliberately narrow and is not equivalent to CodeRabbit or a complete audit.
Gitleaks uses its built-in defaults plus local exclusions, not a credential-validity check.

## Native scanner auto-install safety

`native-tools.json` pins official GitHub asset URLs and SHA-256 archive digests for
Gitleaks 8.30.1 and actionlint 1.7.12 on Linux/macOS/Windows, x86-64/ARM64. These
checksums were obtained from the corresponding GitHub release asset metadata and are
committed for review, not fetched as a new trust decision on every execution.

Downloads are anonymous and bounded. Archive hashes are checked before reading the
binary. Only a single, bounded regular executable is read; archive paths and links are
never extracted. Installs use a lock and atomic replacement. Every cache reuse rechecks
the archive hash and compares the installed binary to that verified archive. A tampered
binary is repaired from the verified cache; a bad archive cannot be used offline.

`--offline` forbids downloads; `--check-tools` also never downloads, but may use a verified
cached archive. `--dry-run`/`--list-checks` do not invoke installers. Ruff and Semgrep still
require the explicit Python environment setup above. No source-build or unverified
fallback occurs if a network policy blocks GitHub release asset redirects. An interrupted
install can leave a lock; inspect before manually removing it.

## Drafnir: automatic install, source registration, discovery and fetch

The script handles Drafnir setup automatically when you request a Drafnir operation.
It creates `.tooling/review/drafnir-<commit>/`, installs pinned build tooling and Drafnir
from the full approved Git commit, then verifies pip's installed VCS provenance. It
never modifies system Python or shell startup files and never substitutes an arbitrary
Drafnir on PATH. Subsequent runs reuse the verified installation. Installation failures
stop the operation. Network access, Python venv/pip and Git are required for first setup.
A concurrent/stale install lock causes failure; inspect the lock before removing it manually.

```sh
# Register an external skill source using Drafnir add-source (not our own review skill).
python3 review.py --add-source https://github.com/trailofbits/skills \
  --skill-ref c8b882174a4a67ef0ff56ea9eb1f02fd62e764e5

# Uses Drafnir list and its persisted source metadata; JSON descriptions are untrusted data.
python3 review.py --list-skills
python3 review.py --list-skills --offline

# Fetch for inspection, without scanning, following instructions, or executing companion scripts.
python3 review.py --get-skill differential-review \
  --skill-source https://github.com/trailofbits/skills \
  --skill-ref c8b882174a4a67ef0ff56ea9eb1f02fd62e764e5

# Install/reuse Drafnir, fetch the external skill and run local checks.
python3 review.py --base origin/main --fetch-skill \
  --skill-source https://github.com/trailofbits/skills \
  --skill-ref c8b882174a4a67ef0ff56ea9eb1f02fd62e764e5 \
  --skill-name differential-review
```

`--add-source`, `--list-skills` and `--get-skill` are standalone source-management
modes: no comparison base or scanners required, and they do not claim a completed review.
They emit JSON. Registration/list state lives in ignored `build/review/drafnir-sources/`.
Skill downloads remain isolated per fetch in `build/review/skills/` to avoid collisions
between identical skill names from different sources. The source and full commit remain
explicit for each fetch; registering a source does not authorize executing it.

`--offline` forbids installation and network source operations; cached listing works
only if managed Drafnir is already installed. List-checks, tool diagnostics, dry-run and
ordinary local-only reviews do not install Drafnir (they may install missing native scanners). Normal review without `--fetch-skill`
still supplies the local project skill; external skill review requires the external path.
GitHub credentials may be used for explicit source reads, but are never passed on the
command line or written to reports. Installation downloads code; it does not upload project
source. Fetched instructions remain untrusted: an agent must inspect and apply them, and
report its reasoning separately. Fetching alone is not a security review.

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

## Selected skill evidence

Report schema 3 separates `project_skill` from the selected `skill`. After a successful
external fetch, `skill` and console guidance point to the verified external path/hash,
source and commit. A failed or merely planned external fetch leaves `skill` null rather
than silently falling back to local guidance. Drafnir provenance checks use explicit exit
logic, not Python assertions; `PYTHONOPTIMIZE` cannot disable the source/commit check.
