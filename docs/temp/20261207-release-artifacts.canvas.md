---
title: Release artifacts — quota fix, retention, and CDN mirroring
type: Plan
date: 2026-12-07
status: Proposed — implementing
tags: ci, release, artifacts, github-actions, cdn
related: [.github/workflows/release.yml, docs/main/pipeline.md, scripts/sync_cdn_assets.py]
---

# Canvas: release artifacts and the GitHub release page

**Skill:** `android-ci` (`skills/android-ci/SKILL.md`) — "CI, GitHub Actions for Android …
upload APK, artifact". Secondary: `android-release-versioning` for the release/distribute step.
Routed via `skills/readme.md`.

---

## 0. The reported problem, in the user's words

> "we're having issues in artifacts. also for release to GitHub page action. … when I check
> the release to GitHub page, it should skip the upload artifact then go straight up to
> uploading to release. And then for the artifact, add retention date + mirroring it to
> Heighxomium/repo.cdn/releases/latest (whenever mirroring, make sure to delete the contents
> first of the releases/latest then adding fresh packages to avoid filling up the directory)"

## 1. Measured facts

Everything below is from the repository, the Actions API, or the two repo APIs on 2026-12-07.

### 1.1 The actual failure is a storage quota, not a broken build

`build-release` step 14 (`Upload release APK & AAB artifacts`) fails with:

```
Failed to CreateArtifact: Artifact storage quota has been hit. Unable to upload any new artifacts.
```

Every other step in that job succeeds — checkout, validate, version, JDK/SDK, **build**,
**hardening gate**. Only the upload fails.

### 1.2 Why the quota is hit, and why it matters which repo

| Repo | Visibility | Artifact/release storage |
|---|---|---|
| `heighxomium/repo.001` | **private** | metered against the account quota |
| `heighxomium/repo.cdn` | **public** | GitHub-hosted storage is free; quota does **not** apply |

So the fix is not "upload less" — it is **stop parking release binaries in a private repo**.

Current artifact state: `total_count: 0`. The bundles have already aged out (`retention-days`
defaulted to 90; they are gone), yet **the quota is still reported full**. That means
clearing artifacts is not something this change can rely on, and the release path must not
depend on artifact storage at all.

### 1.3 The `ci` job already solved this; `build-release` was left behind

`release.yml:305-320` carries this comment on its artifact step:

> "A missing artifact (including the repository's artifact storage quota being exhausted) must
> never fail a job whose compile, tests and lint already passed"

and applies `if: always()` + `continue-on-error: true`. **`build-release`'s analogous step has
neither.** So the same failure that was deliberately defused for CI is fatal for releases. That
asymmetry is the bug.

### 1.4 Release binaries never reach the release page

On a quota failure the job fails → `publish-release` (`needs: build-release`, requires
`result == 'success'`) is skipped. The release is never created. There are **no GitHub
releases on `repo.001`** — consistent with this having always failed.

### 1.5 Constraints that shape the design

- **`contents: write` on `GITHUB_TOKEN` cannot write to another repository.** Verified at
  `release.yml:676`. The mirror therefore needs the cross-repo PAT the CDN sync already uses
  (`CDN_SYNC_TOKEN`), which is scoped to `repo.cdn`.
- **`build/hardening/report.json` is generated in `build-release` and nowhere else.** It is
  not a committed file, so any job that publishes it must be the job that ran the gate — an
  argument for publishing inside `build-release` rather than in a follow-up job (§3.2).
- **Release version is `v.%Y.%m%d.<run_number>.<run_id>`** (e.g. `v.2026.1207.42.1234567890`).
- `sync_cdn_assets.py` is JSON-only by design (`--prefix` is honoured; media is deliberately
  excluded). The binary mirror needs different code.

## 2. Options considered

| # | Option | Verdict |
|---|---|---|
| A | Raise/increase the storage quota | Cost; does not fix a design that parks binaries in a private repo |
| B | Just delete old artifacts in CI (`actions/delete-artifact@v4`) | Treats the symptom; the quota is already "full" at count 0 |
| C | **Guarded upload + retention + no artifact dependency for publishing** | **Chosen** — fixes the cause of the failure |
| D | **Mirror the newest binaries to the public `repo.cdn/releases/latest`** | **Chosen** — moves storage to free, public hosting |
| E | Publish the GitHub release from `repo.cdn` instead of `repo.001` | Rejected: the release documents the app build, and `repo.001` is where the tag belongs. Mirror instead of move. |
| F | Build release on every push | Rejected: release secrets are manual-only by design (`release.yml:458`) |

## 3. The plan

### 3.1 `build-release` — stop treating a diagnostic artifact as a gate

- Add `retention-days: 1` (the bundle is consumed by `publish-release` minutes later, in the
  same run; anything longer is pure quota cost).
- Add `continue-on-error: true` with the same reasoning already written for `ci`.

Result: a full artifact quota degrades to a **warning**, exactly as it already does in `ci`.
The hardened APK still fails the build if *it* is broken; only storage does not.

### 3.2 Publish from `build-release` itself — no artifact hop, no rebuild

`[REVISED after implementation]` The first draft rebuilt the APK inside `publish-release` to
make publishing independent of artifact storage. That was wrong twice over: it doubled the
release runtime (~4 min), and the user's actual instruction was to *skip the artifact upload
and go straight to the release* — a rebuild is not "straight".

**Chosen.** The release is created in `build-release`, immediately after the hardening gate,
from `app/build/outputs` — the very binaries that gate just verified:

- `publish-release` as a job is **deleted**; nothing downloads an artifact any more.
- `build-release` gains `permissions: contents: write` (the deleted job had carried it; the
  workflow default is `contents: read`).
- The release steps are gated on `github.event_name == 'workflow_dispatch' && inputs.release_mode == 'publish release'`.
  (`[SUPERSEDED]` this first read `inputs.upload_release`; that boolean was replaced by the
  `release_mode` choice — see §7.)
- `gh release view` short-circuits if the tag exists, so the step is idempotent on re-dispatch.
- Zero artifact dependency: if `upload-artifact` fails, the release still publishes.

This is also strictly better than the old design, which could only publish when the artifact
upload succeeded.

### 3.3 The mirror: `scripts/mirror_release_assets.py`

The user's "mirror to `repo.cdn/releases/latest`, deleting the contents first" becomes a small,
testable script rather than a wall of shell in the workflow.

**Contract**

```
python3 scripts/mirror_release_assets.py \
  --source release-assets \
  --target-repo cdn \
  --version v.2026.1207.42.1234567890
```

**Destination:** `<cdn>/releases/latest/` (repo root, **not** under `repo.001/datasets`).

**Algorithm**

1. Make `releases/latest` exist.
2. **Delete every entry inside it** — "delete first" is honoured literally, so a previous run's
   APK/AAB can never sit beside the new ones. Guard: refuse to delete if the resolved path is
   not inside the target repo (path-traversal safe).
3. Copy each `.apk` / `.aab` from `--source`.
4. Write `releases/latest/manifest.json`:
   ```json
   {"version": "...", "publishedAt": "...", "commit": "...",
    "files": [{"name": "...", "bytes": 123, "sha256": "..."}]}
   ```
   Sorted keys, trailing newline, atomic replace — the same writer contract as every other
   asset in this repo.

**Why a manifest:** the deletion is destructive. Without a record, a failed mirror run leaves
`latest/` empty and nothing says which version it *should* have held.

**Why delete-then-copy and not copy-then-prune:** the directory is expected to hold exactly one
version at a time (that is what "latest" means). Copy-then-prune would briefly hold two
versions and could leave a half-mix if the run dies mid-copy.

### 3.4 Skills' recommendations applied while we are here

From `android-ci` §Phase 2 and §Phase 5:

- **Retention everywhere.** `ci` artifacts 90 → **7** days (PR/main builds are
  diagnostic; the skill says 7 for PR builds), `build-release` → **1** day, both with the
  reason stated inline.
- **Never let diagnostics fail a verified build** — the rule already honoured in `ci`,
  now applied to `build-release`.

## 4. Test plan

New `scripts/tests/test_mirror_release_assets.py`, all offline against temp dirs:

| Case | Expectation |
|---|---|
| fresh mirror | `latest/` holds the new APK+AAB, manifest matches |
| **re-run with a different version** | old files **gone**; only the new set present (the user's core requirement) |
| source has no APK/AAB | error, non-zero; existing `latest/` **unchanged** |
| target path escaping the repo | refused |
| manifest is deterministic | same inputs twice → byte-identical manifest |

Plus a **workflow contract test** extending `test_sync_cdn_assets.py`: `release.yml` must
contain the mirror invocation, the token env, and `releases/latest` — the same
"Kotlin/Python/workflow agree" idea already there.

## 5. Caveats that must not be lost

- **`CDN_SYNC_TOKEN` must be a PAT with `repo.cdn` write.** Unverifiable from here (the API
  returns 403 on secrets), and the existing `sync_cdn` job already assumes it. If it is
  missing, the mirror fails loudly rather than silently.
- **Public mirror of a private app's binaries.** `repo.cdn` is public; the release APK becomes
  publicly downloadable. That is the user's explicit intent ("mirroring it to
  Heighxomium/repo.cdn/releases/latest") and matches where the APK is already published, but it
  is worth stating rather than discovering later.
- **Releasing from `repo.001` still writes one release there.** GitHub Releases on a public
  repo are free; we move *artifact* storage, not the release object. If the quota also covers
  releases, `publish-release` may fail at `gh release create` — `[DECIDE: verify after one run]`.

## 6. One-sentence summary

Stop routing release binaries through private, quota-metered artifact storage: keep the
residual artifact upload as a 1-day diagnostic that cannot fail the build, create the GitHub
release in the same job straight from `app/build/outputs`, and mirror the newest APK/AAB into
the public `repo.cdn/releases/latest` after wiping that directory and writing a manifest.

## 7. `[SUPERSEDED]` — `upload_release` became the `release_mode` choice

The owner replaced the `upload_release` boolean with a `release_mode` choice
(`artifact` | `publish release`, default `artifact`) sitting directly after `build_release`:

| `build_release` | `release_mode` | artifact upload | publish + mirror |
|---|---|---|---|
| true | `artifact` | **runs** | skipped |
| true | `publish release` | skipped | **runs** |
| false | either | never (job skipped) | never (job skipped) |

Consequences worth recording:

- The two destinations are **mutually exclusive**, which is the point: artifact mode is the
  only mode that spends metered private-repo storage, and publish mode spends none.
- `continue-on-error` came **off** the artifact step. In §3.1 it was a diagnostic; now that
  `artifact` is a real destination it is the deliverable, and a green build with no downloadable
  APK is worse than a red one. A full quota now points the user at `publish release`.
- Retention went 1 → **7** days for the same reason (the skill's figure for build output).
- `build_release` still gates the job, so "build_release false skips both" needs no extra
  condition — it is enforced one level up.

## 8. `[SUPERSEDED]` — the polish pass: publish only, nested path, APK only

The owner removed the `release_mode` choice entirely and tightened what reaches the CDN.
`publish release` is no longer an *option*; it is simply what a release build does.

**Inputs** — back to three booleans (`update_datasets`, `ci_and_sync_cdn`, `build_release`).
No `release_mode`, no `upload_release`. The artifact upload step is **deleted**, not gated: there
is no artifact-only path, so a release build can no longer produce a downloadable bundle
instead of a release.

**Layout** — `releases/latest` becomes a container of *projects*, matching how the rest of
`repo.cdn` is organised (`repo.001/datasets/…`). The mirror writes `releases/latest/repo.001/`.
A flat layout from the first live release (`releases/latest/app-release.apk`, an `.aab`, a
`manifest.json`) is pruned by the next run, because `latest/` must hold project directories and
nothing else.

**Contents** — exactly two files:

| File | Why |
|---|---|
| `app-release.apk` | the side-loadable build |
| `changelog.md` | generated record: version, publish time, commit, APK size + sha256 |

The `manifest.json` is gone; `changelog.md` carries the same provenance in a form a human
reads, which is what the owner asked for. **The `.aab` never touches the CDN** — it is a store
package, and it lives only on the `repo.001` release page, which continues to carry all three
assets (APK, AAB, hardening report).

**Consequences recorded rather than discovered later:**

- Determinism still holds — the changelog is a pure function of version/commit/timestamp/APK
  bytes, so a re-dispatch with identical inputs produces no spurious CDN commit.
- The refusal rules are unchanged and still tested: no APK in the source → error *before* the
  wipe; prefix escaping the checkout → refused.
- Rule 4 is pinned by three tests (APK-only mirror, "the aab is never mirrored" end-to-end,
  and a legacy-layout migration test), and was verified live by letting `.aab` back into
  `RELEASE_SUFFIXES`, which fails all three.

## 9. `[CORRECTION]` — the file is `release-notes.md`, not `changelog.md`

The owner's §8 instruction said `changelog.md`; that was a slip and was corrected to
**`release-notes.md`**. Everything else in §8 stands.

Two consequences worth recording, because §8 already shipped and merged (#63):

- `CHANGELOG_NAME` / `build_changelog` are renamed to `RELEASE_NOTES_NAME` /
  `build_release_notes`, and the published file is `release-notes.md`.
- The CDN already carries a `changelog.md` from the run that merged #63. Renaming alone
  would leave **both** files describing the same build, so `changelog.md` goes on a
  `RETIRED_NAMES` retire list that `mirror_release()` applies on every non-dry run. The
  retire step is tested directly (not through the wipe, which would mask a missing entry):
  emptying `RETIRED_NAMES` makes that test fail.
