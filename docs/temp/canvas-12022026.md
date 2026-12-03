# Hero Meta Refresh and Manual Data Update

**Status:** Design canvas for discussion. This PR contains no implementation.

## Intent

Keep MLBB Plus useful offline while making hero meta data easier to refresh. A Python script will source hero rates from Rone Arena, calculate the tier, and update the repository's bundled hero catalogue. A GitHub Actions workflow will run it on a schedule and on demand. Installed apps will retain a bundled baseline and may offer an explicit manual download of a newer full catalogue from this repository.

The data updater and the in-app downloader are separate pieces: the updater maintains repository data; the downloader lets an installed app receive a repository update without an APK release.

## Current state

- The full catalogue is app/src/main/assets/heroes.json. It includes hero content, relationships, builds, root metadata, and a stable numeric ID per hero.
- Each hero already has decimal winRate, pickRate, and banRate fields plus a tier. Root and per-dataset metadata include version/date/source fields.
- JsonLoader.loadHeroes() in app/src/main/java/com/mlbb/plus/ui/model/Models.kt loads the bundled asset. Other code treats heroes.json as an authoritative patch manifest, so updates must preserve unrelated fields.
- scripts/validate_assets.py checks JSON syntax, counts and IDs, local image paths, and cross-file references.
- .github/workflows/update-tts-models.yml is a precedent for scheduled and manually dispatched Python maintenance, validation, data commits, and release dispatch.
- Product docs describe the hero and item catalogues as offline-first bundled data.

## Goals

- Refresh winRate, pickRate, banRate, and tier from traceable inputs.
- Preserve all unrelated hero and root content.
- Keep clean installs and normal hero browsing usable offline.
- Let an installed app explicitly check for and install a newer data snapshot.
- Record source, measurement scope, calculation method, and data revision.
- Fail safely on malformed, incomplete, or unmatchable source data.

## Non-goals

- Replacing Kotlin or Jetpack Compose.
- Making hero browsing or the overlay depend on live network data.
- Generating complete new-hero records from statistics alone. Names, skills, descriptions, builds, relationships, and portraits require separate game-data work.
- Updating item, guide, or patch-note content as part of the rate refresh.
- Calling Moonton's undocumented upstream service directly.

## Approaches considered

### 1. Rone Arena hosted public hero-ranking API — selected

The script will request paginated data from Rone Arena's public /api/heroes/rank endpoint. Proposed initial scope: all ranks over the past 7 days, subject to confirmation against the endpoint's supported parameters. Match by stable numeric hero ID and consume its win, ban, and appearance/pick rates.

This avoids depending on Rone's private upstream access key or duplicating its integration with the game service. The public service can still change or be unavailable, so a failed refresh must leave the last good file untouched.

### 2. Query the game's upstream service directly — not selected

Rone posts query payloads to a configured game service and uses a private access key. That upstream interface is undocumented and may rate limit or change. It is a brittle, credential-dependent option for this repository.

### 3. Keep hand-maintained rate estimates — not selected for recurring refresh

This avoids a service dependency but retains manual drift and does not provide a reproducible source for changing rates.

## Rate sourcing and calculation

The source, calculation, and publication stages are distinct:

1. Request a fixed rank and time window from Rone Arena; initially propose rank=all and days=7.
2. Fetch all pages sequentially. Validate response shape, unique IDs, numeric rates, and expected roster coverage before writing.
3. Match records to existing heroes by stable numeric ID, never display name. Do not replace hero descriptions or other content using the rate response.
4. Convert API percentage values to the decimal representation used by heroes.json; for example, 54.25 becomes 0.5425. Validate that each percentage is finite and between 0 and 100.
5. Calculate tier using the MLBBDex-published method:

   score = win rate percent + 0.25 × ban rate percent

   | Tier | Score threshold |
   |---|---:|
   | S+ | 56 or higher |
   | S | 53 to below 56 |
   | A | 50.5 to below 53 |
   | B | 48 to below 50.5 |
   | C | below 48 |

   Pick rate is recorded but does not add to the tier score. This reproduces MLBBDex's described formula; it is a project choice, not a formula supplied by Rone Arena.

6. Update only the three rates, tier, and dataset provenance/version metadata. Preserve hero order and other fields. Write a temporary output, validate the complete result, then atomically replace heroes.json.

Recommended initial failure rule: if source coverage is incomplete, IDs are unknown or duplicated, rates are invalid, or a request fails, exit unsuccessfully and leave the existing file untouched. Whether missing-rate heroes should retain old values is still open; mixed measurement dates would need to be recorded clearly.

## Versioning and provenance proposal

Adopt a reserved top-level _meta object across JSON assets over time:

~~~json
"_meta": {
  "schemaVersion": 1,
  "dataVersion": "2026-12-04T08:00:00Z",
  "gamePatch": "2.2.23",
  "source": "Rone Arena API"
}
~~~

- schemaVersion is an integer describing the JSON shape the app can read. Bump it only when a client must change to parse the structure.
- dataVersion is a full UTC timestamp for the generated snapshot and the freshness comparison used by update checks. It changes whenever that file's content changes.
- gamePatch is optional context, not a freshness key; meta rates may change between patches.
- source is optional, dataset-specific provenance. Rank, window, and calculation method should remain explicit in dataset metadata.

For heroes.json, preserve current version, updated, tierUpdated, tierSource, and tierSnapshot fields during migration because current code reads some of them. Add the common metadata first, then migrate other assets without removing legacy fields until their readers are confirmed compatible. Existing guide meta objects contain game content and stay distinct from _meta.

The scope of this shared metadata migration is undecided: it may be a separate task or included in the first implementation.

## Repository workflow proposal

- Add a Python updater under scripts/ and a workflow under .github/workflows/.
- Run weekly and through workflow_dispatch. Make source calls sequentially and handle throttling, unavailable service, and API shape changes.
- Run scripts/validate_assets.py before publishing the generated file.
- Recommended publication: open or update a PR containing the heroes.json diff for review. Direct commit to main is simpler and matches the TTS updater precedent, but skips review of external statistics. Publication mode is undecided.
- After data is merged, make the release workflow available as appropriate. A push made with GITHUB_TOKEN does not automatically trigger other push workflows; the current TTS workflow explicitly dispatches its release workflow after a data commit.
- Do not store Rone credentials; its proposed hosted endpoint is public. Include a descriptive User-Agent if supported by its API terms.

## In-app update proposal

Keep the bundled heroes.json as the clean-install and offline fallback. Add an explicit “Check for data updates” action that downloads the full repository JSON only when the user asks. Do not fetch rates during normal hero browsing or overlay use.

Compare _meta.schemaVersion and dataVersion, validate the full document and app-required references, store an accepted JSON copy in app-private storage, and replace it atomically. On startup, prefer the last valid downloaded document; otherwise load the bundled asset. Network, parse, compatibility, or validation failure should retain the current valid copy and report the result clearly.

A new-hero edge case needs a policy: the updated JSON may name a portrait that is absent from the installed APK. The rates updater will not create a complete new-hero entry. Before downloaded roster expansion, choose whether portraits are also downloaded and cached, missing portraits use a placeholder, or adding a hero waits for an app release. This affects the existing parser and full-file validation.

## Attribution and service constraints

- Rone Arena's hosted API terms require visible data credit and caching, provide no uptime guarantee, and require written permission for advertising or other commercial use.
- The project says game rates come from publicly accessible game services. The upstream schema and Moonton's exact rate-calculation details are not documented in this repository.
- Attribution does not grant rights to Moonton game assets or separately licensed data.
- Display rank scope, time window, and measurement date with the meta snapshot; do not present the rates as live match outcomes or universal guarantees.

## Open decisions before implementation

1. Workflow publication: create/update a PR for review (recommended), or commit generated data directly to main?
2. Missing source records: fail the whole refresh (recommended for a consistent snapshot), or retain previous per-hero rates and record mixed dates?
3. Rank and window: confirm all-rank, 7-day default; should the app eventually expose other scopes?
4. Versioning scope: adopt _meta in all JSON assets as a separate migration, or limit the first feature to heroes.json?
5. New-hero downloads: download/cache portrait assets, show a placeholder, or wait for an app release?
6. Terms: confirm the app's distribution model is compatible with Rone's hosted API terms, including written permission if ads or commercial use are involved.

## Proposed implementation sequence after design approval

1. Finalize open decisions and the exact endpoint contract/rank scope.
2. Implement the Python updater with safe-write validation and provenance.
3. Add the weekly/manual GitHub workflow and selected publication mode.
4. Add common JSON version metadata and validation for the agreed scope.
5. Implement the in-app manual update, persistence, schema compatibility checks, and fallback, including the new-hero portrait policy.
6. Verify asset validation, updater fixtures and failure paths, Android parser behavior, and clean/offline update paths before release.

This document is a plan only. No application code, data assets, or workflows are changed by this PR.
