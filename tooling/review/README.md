# Local review tooling configuration

`scripts/ci/review.py` and `scripts/ci/native_tools.py` read their configuration from this
directory. **None of it is committed.** A checkout without these files still runs: every check
that cannot be configured reports `unavailable` and the run exits `2` (incomplete), never `0`.

| File | Read by | Required for |
|---|---|---|
| `versions.json` | `review.scanner_pins()` | Pinning `ruff`, `gitleaks`, `actionlint`, `semgrep` |
| `gitleaks.toml` | the `gitleaks` invocation | Local secret rules |
| `semgrep.yml` | the `semgrep` invocation | Local static rules |
| `native-tools.json` | `native_tools.install()` | Checksum-pinned downloads of `gitleaks`/`actionlint` |

## `versions.json`

A flat object of scanner name to semantic version. All four names are required; anything else,
including a malformed value, raises `ValueError` instead of running an unpinned tool.

```json
{
  "ruff": "0.17.6",
  "gitleaks": "8.30.1",
  "actionlint": "1.7.7",
  "semgrep": "1.100.0"
}
```

`ruff` is also pinned in `.github/workflows/release.yml` (`ruff==0.17.6`); keep the two in step.

## `native-tools.json`

Only `gitleaks` and `actionlint` are downloaded. Each entry must pin the exact release version and
the SHA-256 of every platform archive, with the URL GitHub releases actually serves:

```json
{
  "gitleaks": {
    "version": "8.30.1",
    "platforms": {
      "linux-amd64": {"url": "https://github.com/gitleaks/gitleaks/releases/download/v8.30.1/gitleaks_8.30.1_linux_x64.tar.gz", "sha256": "<64 lowercase hex>"}
    }
  }
}
```

A missing entry, a version mismatch or a checksum that is not 64 lowercase hex makes the install a
sanitised `InstallError`, which the review reports as `unavailable`. Nothing is executed from an
archive that fails its checksum, and `--offline` forbids the download entirely.

## Behaviour without this directory

- `scanner_checks()` returns four `unavailable` entries — the run is *incomplete*, exit code `2`.
- `gitleaks` and `semgrep` additionally require their rule file; without it they are reported
  `unavailable` rather than run with defaults nobody reviewed.
- `skills/pre-pr-review/SKILL.md` is reported as `project_skill.available: false`; the agent-skills
  step is a separate, manual part of the procedure (`docs/main/setup.md`).

## Exit codes

`0` every selected check passed · `1` a check failed · `2` incomplete (a check was unavailable,
or setup failed). See `docs/main/setup.md` for the surrounding procedure.
