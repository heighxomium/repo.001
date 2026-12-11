# Technical decisions

Decision records below distinguish currently implemented choices from recommended target changes. They are specific to this repository and should be revised alongside code when implementation changes.

## TD-001 — Keep one Android Gradle module for now

- **Status:** Accepted.
- **Decision:** Keep `:app` as the only app module; create feature/data ownership with Kotlin packages and tests first.
- **Why:** One installable application owns the UI, overlay service, datasets, and platform policy. No feature has independent release ownership or reuse that merits module APIs/build overhead.
- **Alternatives:** Feature Gradle modules; separate data/domain modules.
- **Prevents:** Premature module graph, duplicated Gradle setup, and forced public interfaces before responsibilities stabilize.
- **Future:** Extract a Gradle module only after a package boundary is stable and an independent build/reuse need is demonstrated.

## TD-002 — Compose with unidirectional state flow

- **Status:** Existing and retained.
- **Decision:** Jetpack Compose/Material 3 render immutable state; ViewModels expose `StateFlow` and accept user actions. Lifecycle-aware collection is preferred.
- **Why:** It aligns with Android lifecycle, supports screen-level state tests, and is already used across the app.
- **Alternatives:** XML/View binding; a custom observable UI framework.
- **Prevents:** UI business logic and ad hoc state mutation spread across Activity and composables.
- **Done:** Feature state moved out of the large screen functions — `MainActivity` is platform wiring, `ui/AppRoot.kt` composes, and the six largest screens keep their state while their sections live in `<Feature>Sections.kt`. Test tags and interaction coverage were retained unchanged (see TD-011).

## TD-003 — Introduce a single explicit data repository before broader DI

- **Status:** Repository seam implemented; current production consumers have migrated, with the compatibility facade retained for existing callers/tests.
- **Decision:** `AssetGameDataRepository` builds records and derived indexes locally and atomically publishes one immutable snapshot through `GameDataRepository`. `AppViewModel` consumes an injected app-state provider for summary and guide metadata; `MainActivity` loads the snapshot and `ui/AppRoot.kt` passes it to Compose, where `ui/navigation/AppNavHost.kt` gives every destination its inputs rather than letting any screen read the global facade. `WidgetOverlayService` loads the same repository, captures guide metadata, and enters foreground before asset loading. Keep `GameData` as a compatibility facade for older callers/tests until a separate contract-cleanup step. Do not add Hilt/Koin yet.
- **Why:** Data ownership and test seams are the central boundary problem; a DI framework would not by itself fix the singleton.
- **Alternatives:** Keep `GameData` indefinitely; introduce per-file repositories and a DI container immediately.
- **Prevents:** More screens acquiring direct dependencies on static mutable state, Android `Context`, or parsers.
- **Future:** Revisit DI only when creation/lifecycle of collaborators becomes sufficiently complex to justify it.

## TD-004 — Keep JSON assets as runtime source and Python as the data build pipeline

- **Status:** Existing and retained.
- **Decision:** Continue shipping structured JSON and WebP assets; keep source fetching and transformations in deterministic Python producer scripts. Do not fetch game data at ordinary app startup.
- **Why:** It meets offline-first requirements, supports validation and review in Git, and avoids a backend requirement.
- **Alternatives:** Runtime upstream API calls; database-only bundled content; manually hardcoded Kotlin constants.
- **Prevents:** Runtime availability dependency, divergent copies of game data, and unreviewable values.
- **Future:** Any new dataset requires provenance, schema/version policy, a producer, validation, app integration, and an update manifest entry.

## TD-005 — Preserve the validated generation installer; do not add Room now

- **Status:** Existing and retained.
- **Decision:** User-triggered updates download a complete declared generation, validate it in app-private staging, and atomically activate it. No Room/SQL store is introduced.
- **Why:** Data is read-mostly and updates are atomic whole-file snapshots. Current lookup indexes are built at load time.
- **Alternatives:** Replace files individually; use Room as a second source of truth.
- **Prevents:** Partial updates, stale mixed-generation references, and duplicated database/schema migrations.
- **Future:** Consider a database only if measurements show unacceptable load/query cost or the product gains incremental user-authored data.

## TD-006 — Preserve tolerant mapping only for documented optional data

- **Status:** Existing and retained with a migration caution.
- **Decision:** Existing `org.json` mapping remains until fixtures prove a typed parser replacement is behavior-compatible. Required references and generation validity remain strict.
- **Why:** Current assets contain legacy aliases, optional data, mixed scalar representations, and rows that should degrade gracefully.
- **Alternatives:** One-shot conversion to generated Kotlin serialization models; broad exception swallowing.
- **Prevents:** Silent loss of valid catalogue fields or rejection of compatible older CDN generations.
- **Future:** Add schema fixtures and equivalence checks before consolidating parser implementations. The equivalence checks now exist for the vocabulary that was typed (`TypedDataContractTest` asserts the typed tier/status/recipe values against the previous string rules for every bundled record), which is the precondition this decision asked for; no parser was replaced.

## TD-007 — Keep Android integrity and overlay platform code separate from features

- **Status:** Existing and retained.
- **Decision:** Keep integrity probes/policy/native sentinel in `security`; keep overlay service/receiver at the Android platform boundary. Features depend on their public state/actions, not internal Android probes.
- **Why:** These are platform-specific concerns with lifecycle/security requirements unlike catalogue/business logic.
- **Alternatives:** Put checks in every screen; have overlay widgets own service/network lifecycle.
- **Prevents:** Security policy and service lifecycle being duplicated in UI.
- **Future:** Preserve current tests and least-privilege behavior when moving packages.

## TD-008 — Fail closed for automated release signing

- **Status:** Implemented in this change.
- **Decision:** The manual release workflow requires `RELEASE_KEYSTORE_BASE64`, `STORE_PASSWORD`, and `KEY_PASSWORD`; it exits before building or publishing when any is missing. Local developers may still build with the documented public test key, but the workflow cannot publish it.
- **Why:** Existing workflow could publish a test-key-signed artifact when secrets were absent, contradicting its own test-only warning.
- **Alternatives:** Continue with a test key and rely on a notice; fail only in a post-build verifier.
- **Prevents:** Accidental publication of a publicly reproducible test-signed artifact.
- **Future:** Keep release verification requiring a signer pin; default to the upload-key fingerprint, but configure optional `EXPECTED_CERT_SHA256` to the Play app-signing fingerprint when Play App Signing is enabled. Rotate upload credentials via GitHub secrets only.

## TD-009 — Remove unused tracked signing-looking files, retain explicitly public test key

- **Status:** Implemented in this change.
- **Decision:** Remove `app/keystore/default.p12` and `app/keystore/secrets.txt` from the current tree; retain only the documented public `mlbb-test-release.jks`, used by local test signing and integrity labeling. Keep ignore patterns for private key formats and secret files.
- **Why:** The removed files were not referenced by build or CI, and their presence contradicted the documented key policy. The test JKS is intentionally public and is not a production credential.
- **Alternatives:** Leave unused material tracked; delete every keystore including the explicit test signer.
- **Prevents:** Future accidental reuse of unused signing artifacts and confusion about the allowed tracked key.
- **Future:** Treat the key material in the removed `secrets.txt` as compromised and rotate/revoke it if it was used. Deleting a file in a new commit does not erase Git history.

## TD-010 — Verify cheaply and report unavailable checks honestly

- **Status:** Applied to this change.
- **Decision:** Run offline Python tests and asset validation locally; do not claim Gradle tests or APK builds passed without a JDK/Android SDK. Use CI for Android verification.
- **Why:** The current environment has no Java executable or `JAVA_HOME`.
- **Alternatives:** Infer build success from source or suppress the missing tool failure.
- **Prevents:** Fabricated verification claims and untested architectural moves.
- **Future:** Add/retain CI tasks for debug compilation, unit tests, release compilation, and hardening verification.

## TD-011 — Split screens by section ownership, and make the sections `internal`

- **Status:** Implemented in PR #72.
- **Decision:** A large screen keeps its header, tab row, state and derived lookups; its rows, tiles, cards and sheets move to a sibling `<Feature>Sections.kt` as `internal` composables. Navigation moved out of the Activity into `ui/navigation/` — `AppShell.kt` (chrome), `AppNavHost.kt` (graph), `AppNavigator.kt` (the only holder of the `NavHostController`), `AppNavigationState.kt` (pure route matching).
- **Why:** `private` sections can only be tested by driving the whole screen, which needs the full dataset and cannot isolate one row. `internal` gives package tests a seam without widening the app's public surface. Extracting the navigator means a screen cannot pop, replace or re-parent the back stack on its own, and route questions ("does the bar show", "which tab stays lit") became pure functions.
- **Alternatives:** Split by line count; keep everything in the screen; introduce a per-feature module; make sections `public`.
- **Prevents:** 700-line composables, tests that can only assert whole-screen behaviour, and navigation rules duplicated at each call site.
- **Future:** The package move (`feature.<name>`, `core.*`) is a rename with no new seam and stays separate. Do not turn `internal` sections into a public API.

## TD-012 — Type the data vocabulary, keep the raw string, report every skip

- **Status:** Implemented in PR #72.
- **Decision:** Tier, publication status and the shop-recipe ladder are typed at the domain boundary (`TierBand`/`HeroTier`, `HeroStatus`, `ItemStatus`, `RecipeTier`) while the raw source strings stay on the records. A value outside the published vocabulary is never coerced: an unrecognised tier keeps its verbatim text and sorts last, an unrecognised item status is not available, an unrecognised hero status stays live and is flagged. Every record a tolerant reader skips, every file it cannot read and every sidecar row that matches no catalogue id is collected into `DatasetDiagnostics` and published with the snapshot.
- **Why:** The ambiguity was in the vocabulary, not the parser. Before this change four functions re-derived tier meaning from string prefixes (`UiKit.tierSemanticColor`, `HeroesScreen.normalizedHeroTier`, `HeroesScreen.tierRank`, `ItemsScreen.itemTierRank`) and eight call sites compared `status == "active"`; now one `TierBand.of` owns the prefix rule and no site compares the status string. Typing removes the re-derivation without a parser migration, and the report turns "the list is short" from a silent outcome into a stated fact with a reason.
- **Alternatives:** Migrate the assets to Kotlin serialization; keep string comparisons; coerce unknown values into the nearest band; log skips to logcat only.
- **Prevents:** Invented tiers or availability, divergent band rules between screens, and silent record loss.
- **Future:** Extend the same pattern to other published vocabularies only when a second call site needs the rule. Keep `org.json` until fixture parity justifies a parser change (TD-006).


## TD-013 — One canonical spelling per relation; fold the legacy name at load

- **Context:** The relationship data grew two vocabularies. Heroes carried `counters` / `counteredBy` / `synergies` **and** `goodAgainst` / `badAgainst` / `goodWith` / `bestPartners`; items carried up to eleven keys for three relations. Both spellings reached the app: `Hero` had seven list fields, four of them unread by any screen, and `Item.counters` held hero ids that the item↔item key of the same name shadowed. 23 items' counter lists went unread because the loader preferred the empty canonical key.
- **Decision:** One field per relation per entity — heroes `counters` / `counteredBy` / `synergies`; items `goodAgainstItemIds` / `badAgainstItemIds` (JSON keys `goodAgainst` / `badAgainst`) and `goodAgainstHeroes` / `badAgainstHeroes` / `goodWithHeroes`. The legacy names are deleted from the models and folded into the canonical field **while parsing**, in a fixed preference order, so a pre-collapse generation downloaded from the CDN — or mirrored there before this change — still resolves instead of rendering an empty Matchups tab. `validate_assets.py` fails on a record that stores one relation twice, warns on a disagreeing pair and on a key whose ids live in the other catalogue, and fails on an id in neither.
- **Why fold rather than cut:** The CDN mirror and any installed override can lag the APK by a generation, and the dataset contract's rule is additive keys with defaults (data.md §10). A loader that only reads the new spelling would turn an old generation into missing content — the failure mode this decision exists to remove.
- **Consequence:** `items/matchup.json` lost 500 duplicate keys (44.8 → 25.8 KB). Five items' legacy `counters` lists disagreed with their canonical `goodAgainstHeroes` and were dropped, not merged, on the evidence in data.md §4; the ids are in git history. Both catalogues' `schema` glossaries now document the canonical spelling and the fold.
- **Future:** When a producer is written for `items/matchup.json` (it has none today — see pipeline.md §2), it must emit canonical keys only; the fold stays as tolerance for downloaded generations, not as a licence to write both.


## TD-014 — One consolidated provider credit, linked from the data instead of repeated beside it

- **Context:** Rone's hosted-API terms ask for a visible credit wherever its data is shown ([`docs/main/links.md`](docs/main/links.md) §4). By 2026-12-09 the app satisfied that literally: the sentence, or a scoped form of it carrying all three required elements, was printed on seven surfaces — the Heroes list, Home's tier row, four Hero Detail cards, the Matchups tab's source line and the Settings dataset card — and the data-driven `attribution` lines added six more (Hero Detail's Builds, emblem/talents and Academy footer, the META STANDING subtitle built from `Hero.tierSource`/`tierUpdated`, and both Item Detail tabs). Several of them repeated the rank scope, the trailing window and a snapshot date as well. Thirteen places to keep in step, each a line of small grey text under the table the reader actually came for.
- **Decision:** The credit is rendered **once**, in a DATA SOURCES & CREDIT block at the end of Settings → Data status & troubleshooting (`DataSourcesCredit` in `SettingsSections.kt`), and every surface that shows provider data carries a small **"API source"** text button (`ApiSourceLink` in `AcademyComponents.kt`, 13 tagged call sites) that selects the Settings tab, expands that section and scrolls to it. The label names no provider, and no rank scope, trailing window or snapshot date stays beside the data — the owner's explicit choice, 2026-12-11. The block says more than any inline line did: the prescribed sentence, then what Rone, MLBBDex, the wiki (CC BY-SA) and this repository's guides each supply.
- **Why:** A compliance sentence copied thirteen times is thirteen chances to drift; the asset side had already shipped a superseded wording in six fields before `sync_attribution.py` existed. One block is one place to keep accurate, and it can carry the per-source breakdown an inline footer never could. The cost is one tap between the data and its credit, which the owner accepted.
- **Arrival plumbing:** `AppRoot` owns an `openDataStatusRequest` counter; `AppNavigator.openDataStatus()` only moves the back stack (`selectTab(SETTINGS)`), `SettingsContent` owns the scroll and consumes the tick, and `DataFilesSection` answers it by expanding. A counter rather than a boolean so two taps in a row are two arrivals and a recomposition cannot replay one; the section takes `openRequest` and a `modifier` and consumes nothing itself, so it stays usable and testable on its own. The scroll waits for `scrollState.maxValue` to settle because the section grows in the same pass the tick arrives.
- **Alternatives:** keep the sentence on every surface; use the terms' short form ("Data: Rone Arena API") inline and keep the full block in Settings; add a dedicated Licences/About screen; hyperlink the provider name in place instead of linking to Settings.
- **Consequence:** the app names its providers one tap from the data rather than beside it — a deliberate departure from the terms' "wherever its data is shown" wording, written into [`links.md`](docs/main/links.md) §4 together with the fallback (restore the short form inline) if the operator reads the clause strictly. The departure is confined to the app's screens: every generated `attribution` field, the CDN mirror, `readme.md` and `overview.md` still carry the full sentence. Seven string resources were deleted and five added (`strings.xml`: 127 → 125); `Hero.tierSource`, `tierSourceUrl`, `tierUpdated`, the `matchupMeta` keys and the Academy `attribution` fields are now parsed but not rendered, joining `trendAttribution` and `counteredBySource`. `ProvenanceLine` survives with one caller: the credit block.
- **Kept inline:** `source_fandom` under a hero's expanded lore. CC BY-SA wants attribution next to the reused text, and the wiki's obligation is not Rone's.
- **Prevents:** a second credit string drifting from `RONE_ATTRIBUTION`, provider names scattered across screens, and a compliance sentence that only a validator reads. `validate_assets.py` fails when the consolidated block drifts or stops naming a source, when `api_source_link` disappears, and when **any other** string resource names the provider (`--strings-xml` points those rules at a copy for the test harness).
- **Future:** a new provider surface (tab, overlay, shared image) links to the block instead of printing its own credit. Do not add a second credit resource; the validator will fail it. If the operator insists on inline credit, restore the short form beside each `ApiSourceLink` rather than the long sentence.
