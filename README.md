# ISA Eye - Budget Your ISA - Android app
## [Web & Infra](https://github.com/dylmye/isa-eye) | [Android](https://github.com/dylmye/isa-eye-android)

A privacy-first app for keeping track of your ISA allowance.

Keep an eye on Indiviual Saving Account balances across your bank accounts, investment managers and more. It's easy to make sure you don't go over your allowances - just add your accounts and keep your contributions up to date.

## Development

### Setup

Ensure you have:

- **OpenJDK 17 or newer** (CI uses 21)
- The **Android SDK** installed, with `local.properties` pointing at it (`sdk.dir=...`) or `ANDROID_HOME` set
- **GraphicsMagick** for icon generation

Install the git hooks once per clone:

```sh
git config core.hooksPath .githooks
```

### Useful commands

```sh
# Build and install the Google Play build on a connected device/emulator
./gradlew :app:installGpeDebug

# Full verification gate: both flavours, unit tests, instrumented-test compile, screenshot tests,
# detekt, ktlint, Android Lint
./gradlew :app:assembleGpeDebug :app:assembleFdroidDebug \
  :app:testGpeDebugUnitTest :app:testFdroidDebugUnitTest \
  :app:assembleGpeDebugAndroidTest :app:assembleFdroidDebugAndroidTest \
  :app:testGpeDebugScreenshotTestDefaultTestSuite \
  :app:detekt :app:ktlintCheck :app:lintGpeDebug :app:lintFdroidDebug

# Just the static analysis (what the pre-commit hook runs)
./gradlew :app:ktlintCheck :app:detekt

# Unit tests
./gradlew :app:testGpeDebugUnitTest :app:testFdroidDebugUnitTest

# Local unit-test coverage (HTML and XML under app/build/reports/coverage)
./gradlew :app:createGpeDebugUnitTestCoverageReport

# Instrumented tests (needs a device/emulator)
./gradlew :app:connectedGpeDebugAndroidTest
```

These are also set up as tasks in VS Code.

### Build flavours

Two product flavours share `:app`:

- `gpe` - the Google Play build. It includes Play Billing and enforces the free limit of four
  accounts. The one-time `full_access` product removes the limit.
- `fdroid` - the F-Droid and GitHub build. It has no Billing client, no `BILLING` permission and no
  account limit.

Both keep the same application ID and version. F-Droid's recipe builds the `fdroid` flavour and the
GitHub release publishes that APK under the existing `me.dylmye.isa-<version>.apk` name. The Play
build is uploaded to Play Console as an AAB; no GPE APK is published on GitHub.

### Release signing

Google Play manages the app signing key, but the uploaded `.aab` still has to be signed with a
developer-held **upload key**. Keep the upload key and its passwords in a password manager or CI
secrets, never in the repository.

Generate the upload key (this path is outside the repo):

```sh
mkdir -p ~/.android-keystores
keytool -genkeypair -v \
  -keystore ~/.android-keystores/isa-eye-upload.jks \
  -storetype PKCS12 \
  -alias isa-eye-upload \
  -keyalg RSA -keysize 4096 -validity 10000
```

Create `keystore.properties` in the repository root (it is gitignored):

```properties
storeFile=/home/<you>/.android-keystores/isa-eye-upload.jks
storePassword=<password>
keyAlias=isa-eye-upload
keyPassword=<password>
playLicensingPublicKey=<base64-play-licensing-public-key>
```

Alternatively, set `ISA_EYE_KEYSTORE_FILE`, `ISA_EYE_KEYSTORE_PASSWORD`, `ISA_EYE_KEY_ALIAS`,
`ISA_EYE_KEY_PASSWORD` and `ISA_EYE_PLAY_LICENSING_PUBLIC_KEY` in the environment (the CI path).
The Play licensing key can also be passed as
`-PISA_EYE_PLAY_LICENSING_PUBLIC_KEY=<base64>`. With no signing values, release builds are unsigned,
which is fine for contributors; the licensing key is public, but the tag workflow requires it for a
release.

```sh
# Play artifact: signed with the upload key, then re-signed by Play App Signing
./gradlew :app:bundleGpeRelease

# Locally signed F-Droid APK, if needed
./gradlew :app:assembleFdroidRelease
```

The Play AAB is written to `app/build/outputs/bundle/gpeRelease/app-gpe-release.aab`; the F-Droid
APK is written to `app/build/outputs/apk/fdroid/release/app-fdroid-release.apk` when signing is
configured. If the upload key is lost or compromised, Play Console can reset it; the Google-held app
signing key is unaffected.

### Google Play `full_access`

Create a one-time, non-consumable product with the ID `full_access` in Play Console and set it to
the lowest price tier. The GPE build queries the localised price from Play and displays that in the
Play purchase dialog; no price is hard-coded in the app.

The GPE build verifies the purchase signature with the app's Base64 licensing public key from Play
Console -> Monetization setup -> Licensing. Supply that key at build time through
`ISA_EYE_PLAY_LICENSING_PUBLIC_KEY`, `-PISA_EYE_PLAY_LICENSING_PUBLIC_KEY=...`, or
`playLicensingPublicKey` in `keystore.properties`. It is injected into the GPE `BuildConfig` only and
is deliberately absent from the F-Droid flavour.

The tag workflow refuses to build a release when the key is missing. Debug GPE builds still compile
without it and log a warning when a purchase has to be verified; release GPE builds reject
unverified purchases.

### Releasing a version

Bump `versionCode` and `versionName` in `app/build.gradle.kts` - the tag workflow rejects a
`versionCode` that is not greater than the previous tag's - then tag the commit:

```sh
git tag vX.Y.Z
git push origin vX.Y.Z
```

A `v*` tag runs three jobs: it validates the version, proves the F-Droid release build is
reproducible, and only once both pass builds both release flavours and attaches these to the GitHub
release:

- `me.dylmye.isa-<version>.apk`, the signed F-Droid flavour. The F-Droid recipe's `Binaries:` URL
  points at exactly this name.
- `me.dylmye.isa-<version>-mapping.txt`, the F-Droid R8 mapping. Keep every one: R8 renames every
  class, so a stack trace from a released build can only be deobfuscated with the mapping that
  produced it.
- `me.dylmye.isa-<version>-gpe-mapping.txt`, the GPE R8 mapping for Play crash reports. The GPE AAB
  itself is not attached to the GitHub release.

The release job needs five repository secrets:

| Secret | Value |
| --- | --- |
| `ISA_EYE_KEYSTORE_BASE64` | `base64 -w0 < ~/.android-keystores/isa-eye-upload.jks` |
| `ISA_EYE_KEYSTORE_PASSWORD` | the key's `storePassword` |
| `ISA_EYE_KEY_ALIAS` | the key's `keyAlias` |
| `ISA_EYE_KEY_PASSWORD` | the key's `keyPassword` |
| `ISA_EYE_PLAY_LICENSING_PUBLIC_KEY` | the Base64 Play licensing public key |

Once the release is published, the same job rewrites `fdroid/me.dylmye.isa.yml` to the released
version and commit hash and pushes that to `main`. It is only the staging copy here: F-Droid's
autoupdate adds new builds to its own copy from the tags, so nothing is pushed downstream. The
commit is marked `[skip ci]` because it touches recipe metadata rather than the app. If `main` has
moved since the tag, that push fails instead of overwriting the other change.

### Submitting to F-Droid

`fdroid/me.dylmye.isa.yml` is the [fdroiddata](https://gitlab.com/fdroid/fdroiddata) recipe. Copy it
to `metadata/me.dylmye.isa.yml` in a fork and open a merge request.

It publishes the APK released on GitHub rather than F-Droid's own re-signed rebuild (`Binaries` plus
`AllowedAPKSigningKeys`). F-Droid still builds the tagged commit and only publishes the upstream APK
when the two match byte for byte, which is what the reproducibility check establishes. The recipe's
`gradle: - fdroid` entry builds the no-Billing variant and its `output` is the unsigned fdroid APK.
The recipe's `versionName`, `versionCode` and `commit` must agree with `app/build.gradle.kts` at that
commit, and `commit` is the full commit hash rather than the tag name.

The listing text and graphics deliberately are not in the recipe. They live beside the app in
`fastlane/metadata/android/en-US/`, which F-Droid reads from the source tree:

- `short_description.txt` - the summary, 80 characters at most
- `full_description.txt` - the description, 4000 characters at most
- `images/icon.png`, `images/featureGraphic.png`, `images/phoneScreenshots/`,
  `images/sevenInchScreenshots/` and `images/tenInchScreenshots/` - graphics

Anything in the recipe overrides those files, which is why it carries no `Summary` or `Description`.
They have to be committed before the release is tagged, because F-Droid scans the tree at the
version it builds.

### Licence compliance

CI scans the Gradle dependency graph with the
[FOSSA CLI](https://docs.fossa.com/docs/project-setup/supported-languages/gradle) on every push to
`main`, then runs `fossa test` so a dependency that violates the licence policy fails the build.
FOSSA's server-side Quick Import cannot resolve an Android Gradle build, so the CLI is what
produces the dependency list.

The workflow needs a `FOSSA_API_KEY` repository secret. Use a **Push Only** token from
FOSSA -> Settings -> Integrations -> API Tokens, so the key stored in GitHub cannot read the account.

To reproduce a scan locally, install the CLI and run it from the repository root:

```sh
curl -H 'Cache-Control: no-cache' https://raw.githubusercontent.com/fossas/fossa-cli/master/install-latest.sh | bash
export FOSSA_API_KEY=...
fossa analyze
fossa test
```

`.fossa.yml` limits the scan to the Gradle targets. CLI uploads always use a `custom+...` project
locator, so the CLI-managed project is separate from any source-host Quick Import project for the
same repository.

### Reproducible builds

[F-Droid verifies a release](https://f-droid.org/docs/Reproducible_Builds/) by rebuilding the tagged
commit and checking that it matches the developer's APK byte for byte, so the release build has to
be deterministic. To check that it still is:

```sh
./scripts/check-reproducible-build.sh
```

It builds the current commit twice, in separate clones with different directory lengths, timezones
and locales, and compares the unsigned F-Droid APKs
(`app-fdroid-release-unsigned.apk`) - that is the artifact F-Droid rebuilds against, because the
v2/v3 signature covers every other byte and is copied onto the rebuild by `apksigcopier`.
`diffoscope` will show where two builds diverge. The same check runs on every `v*` tag in CI.

Things that keep it that way, and are easy to break by accident:

- **Build from a clean tree at the tag.** `META-INF/version-control-info.textproto` records the
  commit, so an APK built from uncommitted changes cannot match the tagged source.
- **Keep the Java/Kotlin target pinned.** The Gradle wrapper, the Android Gradle Plugin, R8 and the
  Java/Kotlin bytecode target (17) are fixed in `gradle/libs.versions.toml`, `gradle/wrapper` and
  `app/build.gradle.kts`. The build requests no JDK toolchain (F-Droid's scanner rejects the foojay
  resolver), so CI runs Gradle on JDK 21 to match F-Droid's builder.
- **Keep prebuilt native libraries untouched.** `packaging.jniLibs.keepDebugSymbols` stops AGP
  stripping the SQLCipher libraries when the build host happens to have an NDK installed.
- **Do not feed R8 the Compose source-info mapping.** `composeCompiler.includeComposeMappingFile`
  is off: R8 turns that mapping into synthetic methods, and its ordering follows how the compiler
  and the plugin processed their inputs, so two machines disagree on the dex bytes even for the
  same commit.
- **Keep `-dontoptimize` in `app/proguard-rules.pro`.** R8's outliner picks the parameter type for
  a synthesised shared method from whichever call site it saw first, and that choice changes
  between builds. It flips one residual signature between `Continuation` and `ContinuationImpl`,
  which changes `pg_map_hash` and therefore the embedded `r8-map-id-...`. Shrinking and
  obfuscation still run; only the optimiser is off.
- **Keep `dependenciesInfo` off for the F-Droid flavor.** AGP signs a "Dependency metadata" block
  into the APK by default. Its payload is encrypted, so F-Droid cannot audit it and rejects the
  reference binary outright. The block is only useful to Play, so the GPE flavor keeps it.
- **Keep generated data committed.** `assets/seed.sql`, `assets/help` and the launcher icons are
  generated by `scripts/` and checked in, so the build itself runs no generator.

### Screenshot tests

The UI is covered by [Compose Preview Screenshot Testing](https://developer.android.com/studio/preview/compose-screenshot-testing-with-testsuites),
which renders the previews in `app/src/screenshotTest/` host-side with layoutlib - no device or
emulator needed.

```sh
# Compare against the committed reference images
./gradlew :app:testGpeDebugScreenshotTestDefaultTestSuite

# Re-record them after an intended UI change
./gradlew :app:updateGpeDebugScreenshotTestDefaultTestSuite
```

Reference images live in `app/src/screenshotTestDefaultGpeDebug/reference/` and are **committed** -
they are the golden files. The suite targets the GPE debug variant because the free-limit card is
GPE-only; the F-Droid UI is the same minus that card. A failing run therefore means either a
regression or a change you meant to make and need to re-record. Every preview carries
`@PreviewTest`; the window sizes, themes and font scales come from the multi-preview annotations in
`WindowSizePreviews.kt`.

### Store listing screenshots

The published listing assets live in `fastlane/metadata/android/en-US/images/`:

- `phoneScreenshots/` - marketing phone captures, 1080x1920 (9:16)
- `sevenInchScreenshots/` - marketing 7-inch tablet captures, 1920x1200
- `tenInchScreenshots/` - raw 10-inch tablet captures (1600x2560) and raw desktop
  captures (3840x2160)
- `featureGraphic.png` - the 1024x500 banner
- `icon.png` - the 512x512 Play listing icon

F-Droid reads each set from its matching folder. Google Play wants 16:9 landscape or 9:16
portrait captures for its large-screen slots, with a short edge of at least 1080px, and
recommends at least four. Upload the desktop set to the Chromebook/large-screen slot and the
tablet set to the 10-inch tablet slot.

The source artwork stays in `art/`: `play-store-phone-*.png`, `play-store-7in-*.png`,
`play-store-banner.png`, `play-store-icon-512.png`, and the raw emulator captures under
`art/store-screenshots/raw/{phone,tablet,desktop}/`. Copy the chosen artwork into fastlane
when it changes; F-Droid only reads the fastlane copies.

They are captured with the SDK emulator, without Android Studio. The `desktop_large` AVD
profile is a 1920x1080 Googlebook-shaped device; `wm size` and `wm density` then produce all
three targets in the same AVD:

```sh
# One-off setup
sdkmanager "emulator" "system-images;android-37.0;google_apis;x86_64"
echo no | avdmanager create avd -n isa-desktop \
  -k "system-images;android-37.0;google_apis;x86_64" -d desktop_large

# Boot headless.
$ANDROID_HOME/emulator/emulator -avd isa-desktop \
  -no-window -no-audio -no-snapshot -gpu host

# Install the debug build, then open Help -> Backup & restore to import a populated
# .isabackup (push it to /sdcard/Download/IsaEye/ first). Use demo data, never real balances.
adb install -r app/build/outputs/apk/gpe/debug/app-gpe-debug.apk

RAW=art/store-screenshots/raw

# Phone (9:16)
adb shell wm size 1440x2560
adb shell wm density 560
adb exec-out screencap -p > "$RAW/phone/01-insights.png"

# Desktop / Googlebook (16:9)
adb shell wm size 3840x2160
adb shell wm density 320
adb exec-out screencap -p > "$RAW/desktop/04-desktop-insights.png"

# Tablet (9:16)
adb shell wm size 1600x2560
adb shell wm density 320
adb exec-out screencap -p > "$RAW/tablet/01-tablet-insights.png"

# Put the AVD's own display back afterwards
adb shell wm size reset
adb shell wm density reset
```

`screencap` writes a 32-bit PNG; strip the alpha from the raw captures before publishing them.
The marketing artwork keeps its own alpha for the rounded device edges:

```sh
RAW=art/store-screenshots/raw
for f in "$RAW"/*/*.png; do magick "$f" -alpha off "$f"; done
```

The app's adaptive layout depends only on window size, so the same sizes work on a physical
tablet or Googlebook. Check the status bar and any account names before committing a
capture: the emulator starts with a clean bar, but a real device will not.

### Pre-launch report

`fastlane/prelaunch-report/robo-script.json` drives the Play pre-launch report
through adding an account, recording a contribution, setting an
auto-contribution and goal, then checking Insights and Help. Upload it under
**Test and release > Testing > Pre-launch report > Settings**. The
[companion README](fastlane/prelaunch-report/README.md) lists the test tags the
script depends on and the seed-data date it assumes.

### Debugging on device

Android Auto Backup is disabled in every build. The database is encrypted with a key held by
Android Keystore, so a backup would not be restorable on another device anyway. Use the backup
button on Help to export a `.isabackup` file. Uninstalling resets local state:

```sh
# Wipe the app's data without uninstalling
adb shell pm clear me.dylmye.isa

# Follow just this app's logs
adb logcat --pid=$(adb shell pidof -s me.dylmye.isa)

# Launch without reinstalling
adb shell am start -n me.dylmye.isa/.MainActivity
```

### Database (Room)

- Schemas are exported to `app/schemas/` (`exportSchema = true`) and **committed** - they are the migration history and are required for migration tests.
- When you change entities: bump `@Database(version = ...)` and add a `Migration` (or an `@AutoMigration`). Never change the schema without bumping the version.
- That rule has one exception in the history: the product-type colour column landed before
  v0.1.0, when nothing had shipped, so it was covered by `fallbackToDestructiveMigration`
  rather than a migration. From v0.1.0 onward, a schema change needs a real migration.
- Reference data is seeded from `app/src/main/assets/seed.sql` on first create and whenever `SeedData.SEED_VERSION` changes.
- The database is encrypted with SQLCipher. The random key is wrapped by an Android Keystore key and
  stored in `noBackupFilesDir`; it never leaves the device.

### Backup and restore

There is no cloud backup. The Help app-bar button opens **Backup & restore**, which exports or
imports a `.isabackup` file. On first use the app asks for a folder, remembers the grant, and keeps
its files in a dedicated `IsaEye` subfolder inside it so they never mix with other files.

- Export creates a SQLCipher database encrypted with the optional passphrase. Leaving the passphrase
  empty produces a plaintext SQLite file, and the app warns before doing so.
- Import validates the file, builds a replacement encrypted with this device's Keystore key, and
  swaps it into `isa-eye.db` with a safety copy of the old database. If anything fails, the old
  database is put back and the current data is unchanged.
- Files are named `isa-eye-backup-YYYY-MM-DD-HHmm.isabackup`; the export sets an `ISAE`
  `application_id` and the current Room `user_version` for validation.

### Updating seed data

`seed/*.ts` are vendored from the [dylmye/isa-eye](https://github.com/dylmye/isa-eye) repo (`db/seedData`). To update:

1. Update the files in the web repo first, then copy them into `seed/`.
2. Regenerate the SQL asset (requires Node 22.6+, which strips TypeScript types natively):
   ```sh
   node scripts/generate-seed.mjs
   ```
3. Bump `SeedData.SEED_VERSION` so existing installs re-apply the seed.

### Launcher icons

Regenerate the PNG launcher icons:

```sh
scripts/generate-launcher-icons.sh
```

## License

ISC. Third-party notices, including SQLCipher's BSD licence, are in
[`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).
