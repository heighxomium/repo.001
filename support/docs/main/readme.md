# Main documentation — the current build

Everything here describes **what the repository does at this commit**, derived from the source. Dated records, plans and the change history are in [`../temp/`](../temp/readme.md).

## Reading order

| If you are… | Read | It answers |
|---|---|---|
| New to the project | [`overview.md`](overview.md) | What the app is, who it serves, what it can do today, the principles and quality gates |
| Looking for a screen or widget | [`screens.md`](screens.md) | Navigation graph, every screen's tabs/cards, the floating overlay's shapes and modes, test tags |
| Changing code | [`structure.md`](structure.md) | Repository map, startup and data flow, runtime boundaries, where a change lands |
| Changing data | [`data.md`](data.md) | Every JSON file: shape, keys, producer, consumer, version rule, seed coverage |
| Running the data pipeline | [`pipeline.md`](pipeline.md) | Producers, shared client, validator, workflows, the retired mirror, provider terms and attribution |
| Building or releasing | [`setup.md`](setup.md) | Toolchain, build/test commands, signing and the signer pin, APK verification, device permissions, troubleshooting |
| Hardening a release | [`hardening.md`](hardening.md) | Lane status, what is applied at runtime, the release checklist |
| Adding an icon | [`icons.md`](icons.md) | The Tabler registry, lane emblems, license |
| Looking something up | [`links.md`](links.md) | Platform/library references, data providers, provenance and methodology |

## Conventions used in these documents

- File paths are repository-relative (`support/scripts/…`, `app/src/main/java/com/mlbb/plus/…`); Kotlin paths drop the `com/mlbb/plus/` prefix after the first mention.
- "Producer" means a Python script under `support/scripts/` that fetches upstream data and writes bundled JSON; "consumer" means the Kotlin code that reads it. No producer runs on the device.
- Rates are fractions in the data (0–1) and percentages in the UI.
- Test tags are listed per screen in [`screens.md`](screens.md) for instrumentation and Compose UI tests.
- Counts (heroes, items, endpoints, tests) are the numbers in this commit's assets and source; when a number changes, the line changes with it.
