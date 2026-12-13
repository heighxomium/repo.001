# Source release-publisher and embedded-pin audit

## Changes and scope

The source `release.yml` legacy `build_release` input and entire `build-release` job are removed, including its version allocator, signing-secret access and `gh release create`. Local Gradle release builds remain possible. CI, dataset updates, opt-in private debug diagnostic artifacts and public JSON sync remain. Before script grouping, JSON sync was compared byte-for-byte against the Phase A state. The subsequent directory reorganization updates only its script paths/module commands; the JSON sync gates and publication scope are preserved.

All eight local workflow files were searched for Android release tasks and GitHub release publication. The corresponding eight remote workflow registrations were also enumerated read-only. The legacy job was the only identified Android release publisher in these source workflows. Other contents-write jobs support dataset commits or branch deletion; the private dataset publisher is not an APK publisher.

This is not proof that external processes cannot publish. PAT holders, GitHub Apps, authorized people, external CI and workflows in other repositories can potentially publish independently. Those must be inventoried by the owner. Old workflow revisions may also be dispatched on old refs by authorized users. Removal takes effect for the updated workflow revision after merge; it is not a repository-wide server-side publication lock and does not revoke credentials or cancel old runs. No such settings or credentials were changed.

## What the current hardening gate actually proves

`scripts/security/hardening_lanes.py::_pinned_signer_cert` reads **only** `os.environ['EXPECTED_CERT_SHA256']`. It checks for a nonempty 64-character hex value. It does not read signer certificates, BuildConfig/DEX constants or native pin data from the APK. The output/help now states this explicitly. Existing ZIP entry checks prove only that both `libsentinel.so` entries exist, not their pin values or enforcement logic. R8 mapping and manifest-debuggable checks are independent checks, not signer authorization.

## Finished APK: reliable checks and limitations

1. Run Android SDK `apksigner verify --verbose --print-certs` on the exact final APK and compare the parsed signer certificate SHA-256 against an independently approved certificate fingerprint. Fail on tool errors, unrecognized output, unexpected extra signers or an unapproved signer. Compare the certificate digest, not the public-key digest. Do not derive the approval solely from the keystore used by the build. This verifies the APK signature and signer identity, **not the embedded application pin**.
2. Extract the manifest application ID, version name and version code from that same APK, rather than trusting build environment variables. For sideloading the approved pin should match the actual APK signer; Play's installed signer is a separate distribution consideration.
3. The Kotlin pin starts as `BuildConfig.EXPECTED_CERT_SHA256`. R8 may inline, rename or eliminate the original field/class, so finding a matching DEX string is only corroboration. Absence of that field or a simple string-search result cannot prove enforcement.
4. Native `sentinel.cpp` defines a 64-byte `kObfPin`, XOR-encoded at compile time using `SENTINEL_SALT`; each ARM ABI has its own binary. Salt comes from versionName's Java hash and versionCode in Gradle, using wrapping unsigned 32-bit arithmetic. CMake builds with `-O2` and hidden visibility; the optimizer may change storage/code layout. There is no stable exported pin getter or verifiable record format. A raw byte search for a recomputed encoding is not reliable proof of the pin used by execution. Checking only one ABI is insufficient.
5. Stronger evidence requires reviewed per-ABI native disassembly/data-flow analysis of the extracted libraries, or a deliberately designed, independently validated artifact inspection interface plus behavioral tests. A future inspectable pin record alone would prove record contents, not that executable code uses them. Do not call the current gate embedded-pin verification.
6. Behavioral installation/launch tests can corroborate a specific device/ABI path, but are not a universal static proof. The native code deliberately treats the public test key as report-only and permits signer parse failures; it is not a fail-closed release-authenticity verifier. Host tests compile the source separately, not the final packaged ARM libraries. No APK was built, re-signed or installed for this investigation.

## Pending gates and historical audit

The highest distributed versionCode remains unknown. Ten historical release APK assets were inventoried, but downloads redirect to a host unavailable in this workspace; no manifests were inspected. Distribution outside GitHub is unconfirmed. No baseline or production allocation is established here.

The runner agent may prepare its reviewed preflight and release design, but allocation/signing/publication stay blocked pending the verified baseline, legacy/external publisher coordination, independent signer approval and explicit test-release approval. This document does not authorize release execution.
