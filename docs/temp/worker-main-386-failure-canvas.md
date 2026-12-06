# Canvas: Worker (Main) #386 failure

**Date:** 2026-12-06  
**Status:** Analysis and proposed remediation only; no fix or post-fix verification.  
**Skills:** `debugging-error-fixing` (facts → reproduce → isolate → verify → prevent), with `android-ci` for the CI context.

## 1. Facts and impact

[Worker (Main) #386](https://github.com/heighxomium/repo.001/actions/runs/47657925035), attempt 1, was manually dispatched on `main` at `15f99542023f521ed0f9f0f5c2da8a8a0f9be14d` on 2026-12-06 13:56 UTC. Its `update-datasets` job completed successfully, including the Python tests, asset validation and commit steps. The `ci` job then failed in **Unit tests, lint and debug build**; `sync_cdn`, `build-release` and `publish-release` were skipped. Skipped does not establish which of the later optional tasks were selected; the workflow gates them on prior results. Dataset commits are not rolled back by a subsequent CI failure.

The dispatch SHA is not necessarily the SHA tested by `ci`: after a selected update, the workflow checks out `main`. The update produced `688b781a6c693fd8f8ad25af035778ecece472e0` (the comparison with the dispatch SHA contains only that dataset commit). Without the raw checkout log, this analysis does not claim to have verified the exact checkout SHA. The Kotlin source discussed below is present at the current branch base and matches the reported line numbers.

**Expected:** the Android code compiles, unit tests/lint/debug build pass, and any selected downstream stages may proceed.  
**Actual:** Kotlin compilation fails before those Android checks can complete. The artifact-upload step reported that none of its configured files existed.

### Exact failure (GitHub check annotations)

From the [failed CI job](https://github.com/heighxomium/repo.001/actions/runs/47657925035/job/146111280674):

```text
e: file:///home/runner/work/repo.001/repo.001/app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt:363:40 Argument type mismatch: actual type is 'JSONArray', but 'List<JSONObject>' was expected.
e: file:///home/runner/work/repo.001/repo.001/app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt:367:44 Unresolved reference 'length' on receiver of type 'List<JSONObject>'.
e: file:///home/runner/work/repo.001/repo.001/app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt:368:35 Unresolved reference 'optJSONObject' on receiver of type 'List<JSONObject>'.
> Task :app:compileDebugKotlin FAILED
FAILURE: Build failed with an exception.
```

The full raw Actions log could not be downloaded in this environment (GitHub redirected it to an inaccessible log-storage host); the exact lines above come from the accessible check annotations, not a reconstructed log.

## 2. Reproduce and isolate

**Observed reproduction:** #386 itself failed as above; earlier PR [run #381](https://github.com/heighxomium/repo.001/actions/runs/47657397688) reported the same three Kotlin errors. This is repeatable across those two recorded runs, but no fresh local reproduction was possible: this sandbox has neither Java nor an Android SDK. No new workflow was dispatched because this request is for analysis, and dataset dispatch can commit to `main`.

**Reproduction command** on a properly provisioned checkout with JDK 17 and the SDK/NDK/CMake versions specified in `.github/workflows/release.yml`:

```bash
./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

The reported first failing task is `:app:compileDebugKotlin`; compilation alone can be checked with `./gradlew --no-daemon :app:compileDebugKotlin`. Do not treat a Python-only run as evidence of Android compilation.

### Root cause: mixed collection types in schema-v2 changes

In `app/src/main/java/com/mlbb/plus/ui/model/DatasetStore.kt`:

- `rone.optJSONArray("heroes")` returns a `JSONArray`, but line 363 passes it to `uniqueIds`, which requires `List<JSONObject>` (line 456).
- `requireObjects(rankingRoot, "heroes", minimum = 100)` returns `List<JSONObject>` (lines 448–453), but lines 367–368 call the `JSONArray` methods `length()` and `optJSONObject()` on that list.
- GitHub's commit history attributes this block to [2d0b0ffaccff](https://github.com/heighxomium/repo.001/commit/2d0b0ffaccff), the schema-v2 ranking merge. That commit's patch introduced the mismatches. #381 proves the same failure existed before #386. Successful push runs are not evidence that the Android build passed: `ci` is enabled on PRs and selected manual dispatches, not ordinary pushes.

This is a compile-time code defect, not evidence of an API outage, a broken dataset fetch, signing trouble, or a Gradle cache problem. Compilation checks both branches regardless of which schema the data uses.

### Second defect exposed by the same change: v2 install validation

Fixing only the compiler errors is insufficient. In `validateDataset` for `heroes.json`, lines 256–258 still unconditionally call `requireObjects(rone, "heroes", minimum = 100)`. Schema v2 deliberately removes `rankings.heroes`; its ranks live on the top-level snapshot `heroes` rows. The current bundled `heroes/ranking.json` has `rankings.schemaVersion = 2`, 133 snapshot rows and 133 positive `compositeRank` values, with no `rankings.heroes`. Therefore, as written, the per-group check would reject that v2 generation *before* the later v2-aware `validateCrossReferences` branch can run. This is a code-path conclusion, not an observed runtime failure: the broken code cannot currently compile here.

## 3. Remediation canvas — recommended minimal scope

1. **Normalize the legacy array to the existing list type.** In the v1 path, use `requireObjects(rone, "heroes", minimum = 100)` before `uniqueIds`. Keep malformed-row, minimum-count, positive/unique ID, and catalog-membership checks; do not silently drop bad rows.
2. **Use list operations for v2.** Count positive `compositeRank` values directly in `snapshotRows` (e.g. `snapshotRows.count { it.optInt("compositeRank", 0) > 0 }`), retaining the existing minimum of 100 and snapshot ID checks.
3. **Make the earlier per-group check compatible with both schemas.** Do not unconditionally demand legacy `rankings.heroes`; retain strict validation when it is present and ensure an absent legacy array proceeds to the existing v2 rank-count/cross-reference gate. Explicitly reject a present but malformed `heroes` value instead of treating it as an absent v2 array. Keep the rest of the generation validation and atomic install behavior intact.
4. **Add focused regression coverage** in `DatasetStoreTest` around `installGeneration`: a valid v1 generation and the bundled v2 generation install successfully; too few ranked v2 rows and invalid/duplicate/unknown v1 IDs or malformed legacy entries are rejected without replacing the active generation. Include a v2 malformed-present-legacy-array case. Test assertions should check the intended validation error, not merely any exception. These are proposed tests, not tests already run.

Avoid unrelated refactors or weakening validation to make CI green. A compile fix plus runtime schema compatibility are both needed for the same ranking-validation change.

## 4. Verification and prevention plan

- [ ] Before the fix, reproduce the three compiler errors in a provisioned Android environment or rely on the two linked failing runs above; record which was done.
- [ ] After the fix, run `./gradlew --no-daemon :app:compileDebugKotlin`, then `./gradlew --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. Record the results and any newly exposed failures rather than assuming they pass.
- [ ] Confirm the new v1/v2 positive and negative `DatasetStoreTest` cases pass and failed installs preserve the active generation. Run `python3 -m unittest discover -s scripts -p 'test_*.py'` and `python3 scripts/validate_assets.py` as separate producer/asset checks.
- [ ] Run the PR CI check on the fix before merging. Review branch-protection requirements so a failed Android `ci` check cannot be mistaken for a successful Python-only push check; do not assume such protection is currently configured.
- [ ] Validate downstream CI/CD separately after merge with a deliberately chosen manual task selection. Dataset update commits to `main` and CDN sync writes to another repository; don't rerun these side-effecting tasks merely to verify compilation. Release building/signing is an additional check, not proven by a debug pass.

**Related but separate:** [run #387](https://github.com/heighxomium/repo.001/actions/runs/47659407133) failed in the release build step. Its accessible annotation says only `Process completed with exit code 1`; its specific cause is not established here. Do not assume it is identical to #386 without its release log.
