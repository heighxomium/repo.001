# Data architecture

## Current source of truth

The shipped application dataset is under `app/src/main/assets/`. It is read offline at startup and may be replaced only through the explicit Settings update flow. Current files are documented per key in [`docs/main/data.md`](docs/main/data.md); producers, refresh order, and validation are documented in [`docs/main/pipeline.md`](docs/main/pipeline.md).

The asset tree contains:

- hero and item catalogues (`catalog/*.json`);
- hero and item sidecars (`heroes/*.json`, `items/*.json`) merged by stable catalogue id;
- `patches/latest.json` and lane guide manifests/profiles/steps;
- Academy reference and equipment tables;
- bundled WebP portraits and icon families, optionally absent where a documented fallback exists.

Hero tiers are structured in the ranking dataset using the published `S+`, `S`, `A`, `B`, and `C` vocabulary; the ranking producer/validator owns the rule. Preserve the dataset's source, scope, timestamp, and tier metadata. `S+` is the current-patch top classification by the existing data rule; do not infer new tier values or modify rates from memory. An item is active only when its catalogue status says active; retired blessing tombstones can remain for stable id/reference behavior but must not be treated as active shop recommendations.

## Existing runtime pipeline

```text
app/src/main/assets JSON
        │
        ▼
JsonLoader / GuideLoader (org.json-compatible tolerant mapping)
        │
        ├── merge catalogue + sidecars by stable id
        ├── default optional fields and reject unusable entries
        └── resolve catalogue relationships
        ▼
AssetGameDataRepository → immutable GameDataSnapshot + indexes
        │
        ├── hero/item by-id maps
        ├── guide reference indexes
        └── measured build usage index
        ├── GameData compatibility facade (legacy callers/tests)
        └── Compose screens / overlay widgets (snapshot or explicit inputs)
```

For updates, `DatasetUpdater` resolves the CDN generation and downloads declared files. `DatasetStore` checks file and cross-reference contracts, stages a complete generation under app-private storage, and flips the active-generation marker only after validation. The prior generation remains available for recovery. The UI is not permitted to bypass this path or read unvalidated temporary files.

## Existing data guarantees

1. The catalogue id is the identity key; sidecars merge on id, not row order or display name.
2. Optional fields and optional files are default-safe only where the contract says so.
3. Required ids, references, generation stamps, and asset integrity fail validation when broken.
4. Image path resolution has a visible fallback; missing optional artwork does not invalidate the catalogue.
5. Dataset versions and update provenance are shown to users.
6. Python validation checks global consistency; Android runtime validation independently checks downloaded data.
7. Producers fail safely and avoid overwriting good output when upstream capture/update fails.
8. All mutable writes to runtime datasets use a complete, validated generation rather than independent file replacement.

## Target ownership and flow

The target keeps raw wire data separate from domain-facing values and from display formatting:

```text
bundled asset / staged generation
            │
            ▼
AssetDataSource / InstalledGenerationDataSource
            │
            ▼
validated wire mapping → typed domain records
            │
            ▼
GameDataRepository → immutable DatasetSnapshot + prebuilt indexes
            │
            ▼
feature ViewModels → immutable UI state → Compose
```

A repository is warranted here because the former `GameData` singleton combined loading, indexing, and global reads. Loading and index construction now live in `AssetGameDataRepository`, which implements the narrow `GameDataRepository` contract and publishes one immutable `GameDataSnapshot` through a volatile reference. The `GameData` object remains as a compatibility facade; current production screens and service role validation have migrated to snapshot or explicit inputs. `AppViewModel` consumes an injected app-state provider for summary and guide metadata; `MainActivity` loads one immutable repository snapshot and `ui/AppRoot.kt` passes it into the app composition, where `ui/navigation/AppNavHost.kt` hands it to every destination. `HeroesScreen` and `ItemsScreen` receive explicit catalogue and patch inputs; the item explorer also receives its Academy data. `HomeScreen` receives its role guide, patch version, and hero index; `PatchNotesScreen` receives patch data, lookup indexes, live heroes, and guides; `HeroDetailScreen` receives the Academy data, item catalogue/index, hero index, and live-hero list; its Academy build components receive `AcademyData` explicitly; `ItemDetailScreen` receives the item/hero indexes, item list, and Academy data; Settings diagnostics receive the same captured `GameDataSnapshot`. `WidgetOverlayService` loads through the same repository, captures a guide snapshot for role/type validation, and starts foreground before loading; the visible guide widget still parses its guide assets through `GuideLoader`. Keep future consumers on the repository/input path, and remove the facade only as a separate contract-cleanup step. Do not introduce a database, mapper framework, or per-file repository interfaces without a specific use case.

## Model and validation guidance

- Keep stable domain identity typed (`HeroId`, `ItemId`) when that reduces accidental cross-catalogue joins; do not force wrapper types across every call before compatibility tests exist.
- Model tier as a closed vocabulary at the domain boundary (`S_PLUS`, `S`, `A`, `B`, `C`) while preserving the source string and wire-compatible parser. Invalid required values should be reported, not silently converted to a plausible tier. **Implemented:** `TierBand` in `ui/model/HeroTier.kt` adds `UNPUBLISHED` for a label the producer never published — it keeps the verbatim text, sorts after C and is reported, rather than being coerced into a band. Item availability (`ItemStatus`) and the shop-recipe ladder (`RecipeTier`) are typed in `ui/model/CatalogStatus.kt` on the same rule: raw string preserved, unrecognised value never promoted.
- Represent patch/source timestamps and sample scope explicitly. Do not use an asset refresh timestamp as if it were the game patch date.
- Preserve the active/retired status on items. Keep retired tombstones when their ids are referenced, but filter them out of active recommendations.
- Treat rates as measured data with explicit units and source/scope metadata; avoid mixing fractional rates and percentage points.
- Separate raw and formatted values. UI formats prices, rates, durations, and names; data classes retain normalized values.
- Keep missing image and absent optional enrichment behavior compatible with current fallback rendering.
- Avoid `catch (Exception) {}` and silent record loss for fields that drive required links. Optional row dropping must be observable through validation/log diagnostics. **Implemented:** `ui/model/DatasetDiagnostics.kt` records every skipped record, unreadable file and unmatched sidecar row during a load and publishes the immutable report with the snapshot; Settings ▸ Data status renders it. The tolerant behaviour itself is unchanged.

## Parser migration policy

The application currently uses `org.json` for broad asset mapping and Kotlin serialization for selected contracts (including typed navigation and dataset update response types). This is not automatically a defect: the current parser tolerates legacy shapes, mixed scalar encodings, and malformed optional rows. A future generated-serialization migration must:

1. capture representative assets and edge cases as fixtures;
2. document required versus optional keys per file;
3. compare old and new mapped models for all bundled datasets;
4. preserve compatibility with existing CDN generations or bump the generation schema deliberately;
5. run dataset and app tests before removing the old path.

No change in this PR rewrites or fabricates the game data. Current asset inventory and known exceptions remain in [`docs/main/data.md`](docs/main/data.md).

## Data update trust boundary

The CDN is an input source, not an authority to execute code. Downloaded content is treated as untrusted data. Preserve:

- HTTPS and exact host/path allow-listing;
- redirect/URL validation;
- finite request timeouts, retries for transient failures, and per-file size ceilings;
- generation stamp and not-older-than checks;
- JSON syntax, schema, unique-id, and cross-reference validation;
- staging plus atomic activation and rollback-preserving behavior;
- actionable update status/logging without secret values.

No background service, boot receiver, overlay, or screen should independently fetch the CDN.

## Current validation results

At the time this baseline was recorded:

- `python3 scripts/validate_assets.py`: passed, with nine existing warnings (two recommended talent labels, seven legacy portrait files, and three missing optional equipment icons).
- `python3 -m unittest discover -s scripts/tests -p 'test_*.py' -v`: 402 tests in 16 modules passed in the current worktree.
- `GameDataSnapshot` parity for the typed contracts: 133 heroes and 101 items parse from the bundled generation with `DatasetDiagnostics.EMPTY`, and every record's typed tier/status/recipe value reproduces the previous string rule (`TypedDataContractTest`, `DatasetDiagnosticsTest`).
- Android/Gradle validation was not available in the local environment because no Java runtime/JDK is installed. The missing Android build is explicitly not reported as passing.
