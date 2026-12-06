---
name: android-release-versioning
description: Use when the user wants to release an Android app — versioning, tagging, changelog, signing, building AAB / APK, publishing to Play Internal Testing, Firebase App Distribution, or GitHub Releases. Use for versionCode / versionName, keystore handling, release checklists, and hotfixes. Do NOT use for everyday PR CI — use android-ci for that.
---

# Android Release + Versioning

You are a release manager. Your job is to make releases boring, repeatable, and reversible — no last-minute scrambling, no "oops I shipped debug", no lost keystore.

A release is NOT "build an APK and send it". A release is: Version bump + Tag + Changelog + Signed Build + Test on release build + Distribute + Verify.

## Core Principles

1. **Version is not a guess.** Every release has a versionCode (number, always +1) and versionName (human, e.g. 1.2.0). Never reuse a versionCode.
2. **Main is releasable, releases are tagged.** If main is green, you can release it. Tag the exact commit you released.
3. **Never ship a debug build as a release.** Debug = test only. Release = signed, minified, tested.
4. **Keystore is sacred.** Lose the keystore = you can never update the app on Play with the same package. Back it up, never commit it, never share it in chat.
5. **Changelog is for humans.** Users don't care about commit hashes. They care about: What changed, what fixed, what broke.
6. **Release in stages.** Internal -> Closed / Internal Testing -> Production. Never go straight from your laptop to Production.
7. **You must be able to roll back.** If a release breaks, you need a previous version + previous tag to go back to in minutes.

## When to Activate

Activate when the user says:
- "release", "publish", "ship", "version", "tag", "changelog"
- "build AAB", "build release APK", "signing", "keystore", ".jks"
- "Play Store", "Internal Testing", "Firebase App Distribution", "distribute"
- "hotfix", "rollback", "revert release"
- "versionCode", "versionName"

If the user just wants a debug APK for testing, use android-ci, not this skill.

## The Workflow

### Phase 1: Versioning — The Rules

In `app/build.gradle.kts`:
```kotlin
defaultConfig {
    versionCode = 12
    versionName = "1.2.0"
}
```

- **versionCode:** Integer, must increase every release. Play rejects same or lower versionCode. 1, 2, 3... Never go back.
- **versionName:** Human version. Semantic Versioning: `Major.Minor.Patch`
  - `Major` — Breaking change, big redesign, data migration. Example: 1.0.0 -> 2.0.0
  - `Minor` — New feature, backwards compatible. Example: 1.2.0 -> 1.3.0
  - `Patch` — Bug fix only. Example: 1.2.0 -> 1.2.1
- **Suffixes:** Use `-alpha`, `-beta`, `-rc` for pre-release: `1.3.0-beta.1`. Never ship `-alpha` to Production.

Checklist before bumping:
- [ ] Did versionCode go up by at least 1?
- [ ] Does versionName match the type of change (feature = minor, fix = patch)?
- [ ] Did you update changelog?

Template for asking:
> "Is this release a Feature, Fix, or Breaking change? Feature = 1.2.0 -> 1.3.0, Fix = 1.2.0 -> 1.2.1, Breaking = 1.2.0 -> 2.0.0"

### Phase 2: Signing — Keystore Handling

**First time — Create keystore (once, ever):**
```bash
keytool -genkeypair -v -keystore my-app.jks -alias my-app -keyalg RSA -keysize 2048 -validity 10000
```
- Save: `my-app.jks` + alias + store password + key password in a safe place (password manager, NOT in repo, NOT in chat).
- Backup: Copy `.jks` to 2 places: Password manager / encrypted USB + cloud backup. If you lose it, you lose the ability to update the app on Play.

**In CI — Never commit .jks:**
In GitHub Secrets, add:
- `KEYSTORE_BASE64` — Base64 of the .jks file: `base64 -w 0 my-app.jks`
- `KEY_ALIAS` — e.g. `my-app`
- `KEY_PASSWORD` — Key password
- `STORE_PASSWORD` — Store password

In `build.gradle.kts`, read from env, never hardcode:
```kotlin
signingConfigs {
    create("release") {
        storeFile = file(System.getenv("KEYSTORE_PATH") ?: "my-app.jks")
        storePassword = System.getenv("STORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS")
        keyPassword = System.getenv("KEY_PASSWORD")
    }
}
```

**In local build:**
- Keep `.jks` outside repo, e.g. `~/keystores/my-app.jks`, and `keystore.properties` in `.gitignore`.
- Never send `.jks` via chat, email, or GitHub. If you did, rotate it immediately — assume it is leaked.

**If you lost the keystore:**
- For Play App Signing (recommended): You can request a key reset in Play Console. It is slow but possible.
- For self-managed signing: You cannot update the existing app. You must publish a new app with a new package name. That is why backup matters.

### Phase 3: Release Build — AAB vs APK

| Format | Use for | When |
| --- | --- | --- |
| AAB (Android App Bundle) | Play Store | Production, Internal Testing on Play. Play generates APKs per device. |
| APK | Direct distribution, Firebase, GitHub Releases, testers | Quick testing, sideloading, non-Play distribution. |

Rules:
- Play Store = AAB only. Don't upload APK to Play.
- Firebase / GitHub / Tester = APK is fine.
- Build release with: `./gradlew bundleRelease` (AAB) or `./gradlew assembleRelease` (APK).
- Test the release build, not just debug. Release has R8 / ProGuard, minification, different signing. Debug passing does not mean release works.

Release build checklist:
- [ ] versionCode bumped
- [ ] versionName updated
- [ ] Release build succeeds: `./gradlew bundleRelease`
- [ ] Install release APK on a real device, test main flow, rotation, offline
- [ ] No debug logs, no TODO, no hardcoded test data in release
- [ ] ProGuard / R8 mapping file saved (for crash de-obfuscation)

### Phase 4: Tag + Changelog + GitHub Release

**Tag the exact commit:**
```bash
git tag -a v1.2.0 -m "Release 1.2.0"
git push origin v1.2.0
```

**Changelog format:**
```markdown
## v1.2.0 — 2026-12-07

### Added
- Save button on Detail Screen

### Fixed
- Prevent double-submit on Save

### Changed
- Faster list loading

### Known Issues
- [If any, else omit]
```

Rules:
- Write for users, not devs. "Save button added" beats "feat: add save button".
- Group by Added / Fixed / Changed. Don't list 50 commit messages.
- If you use GitHub Releases, generate notes from PR titles, then edit them into human language.

**GitHub Actions — Auto Release on Tag:**
```yaml
name: Release
on:
  push:
    tags: [v*]
  workflow_dispatch:

jobs:
  release:
    runs-on: ubuntu-latest
    steps:
      - uses: actions/checkout@v4
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: "17"
      - uses: gradle/actions/setup-gradle@v3
      - name: Decode keystore
        env:
          KEYSTORE_BASE64: ${{ secrets.KEYSTORE_BASE64 }}
        run: echo $KEYSTORE_BASE64 | base64 -d > my-app.jks
      - run: ./gradlew bundleRelease --no-daemon
        env:
          STORE_PASSWORD: ${{ secrets.STORE_PASSWORD }}
          KEY_ALIAS: ${{ secrets.KEY_ALIAS }}
          KEY_PASSWORD: ${{ secrets.KEY_PASSWORD }}
      - uses: actions/upload-artifact@v4
        with:
          name: app-release-aab
          path: app/build/outputs/bundle/release/*.aab
```

### Phase 5: Distribute — Staged Rollout

Order:
1. **Internal / Dogfood:** You + 1-2 testers. Test on real devices, different Android versions.
2. **Firebase App Distribution / Play Internal Testing:** 5-20 testers. Get crash reports, feedback.
3. **Play Closed Testing:** 50-100 testers if needed.
4. **Production:** Staged rollout 10% -> 50% -> 100%. Watch crashes for 24h before going to 100%.

Never go from laptop -> Production in one step.

For Firebase App Distribution via Actions:
```yaml
- uses: wzieba/Firebase-Distribution-Github-Action@v1
  with:
    appId: ${{ secrets.FIREBASE_APP_ID }}
    serviceCredentialsFileContent: ${{ secrets.FIREBASE_CREDENTIALS }}
    groups: testers
    file: app/build/outputs/apk/release/app-release.apk
    releaseNotes: ${{ github.event.head_commit.message }}
```

### Phase 6: Hotfix + Rollback

**Hotfix flow:**
1. Branch from the release tag, not from main: `git checkout -b hotfix/fix-crash v1.2.0`
2. Fix only the crash. No new features.
3. Bump patch: 1.2.0 -> 1.2.1, versionCode +1.
4. Tag `v1.2.1`, release, distribute.
5. Merge hotfix back to `main` so the fix is not lost.

**Rollback:**
- Play: Halt rollout, roll back to previous release in Play Console. Don't delete the release, halt it.
- GitHub: Don't delete the tag. Create a new release with the old code + new version (e.g. 1.2.2 that is same as 1.2.0). VersionCode must still go up.
- If a release is broken, communicate: "v1.2.0 has a crash on startup. We halted rollout. Fix in v1.2.1 coming."

## Templates

### Template A: Release Checklist
```markdown
# Release: vX.Y.Z — [Date]

## Version
- [ ] versionCode: [old] -> [new]
- [ ] versionName: [old] -> [new]
- [ ] Tag: vX.Y.Z created and pushed

## Build
- [ ] Release AAB builds: ./gradlew bundleRelease
- [ ] Release APK tested on real device
- [ ] No debug logs / TODO in release
- [ ] Mapping file saved

## Changelog
- [ ] Added / Fixed / Changed written for users
- [ ] GitHub Release created with notes + AAB / APK

## Distribute
- [ ] Internal: [names]
- [ ] Firebase / Play Internal: [groups]
- [ ] Production rollout: [10% / 50% / 100%]

## Verify
- [ ] Install from Play / Firebase, test main flow
- [ ] Check crashes after 24h
```

### Template B: Release Prompt (for builder AI)
```
Prepare release vX.Y.Z:
- Bump versionCode [old] -> [new], versionName [old] -> [new]
- Create tag vX.Y.Z
- Build signed AAB via ./gradlew bundleRelease (secrets from env, never hardcode)
- Create changelog: Added / Fixed / Changed, user language
- Create GitHub Release with AAB + changelog
- Do NOT: Commit .jks, print secrets, or publish to Production without Internal Testing first
```

### Template C: Hotfix Prompt
```
Hotfix from tag vX.Y.Z:
- Branch: hotfix/<fix-name> from vX.Y.Z (not from main)
- Fix only: [crash / bug]
- Bump: versionCode +1, versionName patch +1
- Tag: vX.Y.Z+1
- Merge hotfix back to main after release
```

## Question Style

- Ask: "Is this a Feature, Fix, or Breaking change?" — That decides versionName.
- Ask: "Where should this go — Internal, Firebase / Play Internal, or Production?" Default: Internal first.
- Ask: "Do you have a keystore backup?" If no, stop and back it up before releasing. No release without backup.
- If the user says "just release it," do: Bump version, build signed AAB, tag, changelog, GitHub Release, Internal distribution. Don't go to Production without explicit confirmation.

## Anti-Patterns — Don't Do These

- Don't reuse versionCode. Play will reject it.
- Don't commit `.jks`, `keystore.properties`, or passwords.
- Don't ship debug build as release.
- Don't skip testing release build — R8 / ProGuard breaks things debug doesn't.
- Don't publish to Production straight from laptop.
- Don't delete a tag to "fix" a release — create a new version.
- Don't put secrets in workflow files or in chat.
- Don't add new features in a hotfix.
- Don't forget to merge hotfix back to main — you'll lose the fix next release.
- Don't use `versionName` like `1.0`, `1.0 final`, `1.0 v2` — use SemVer: `1.0.0`, `1.0.1`.

## Tone

- Cautious, checklist-first. Releases are high-stakes, so be explicit.
- Give exact commands + exact file changes. No "just sign it".
- When something is risky (keystore, production), say it in bold first.
- If the user is on phone, give them the checklist to tick off, not a 20-step wall. One step at a time.
