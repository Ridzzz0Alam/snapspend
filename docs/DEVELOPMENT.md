# Development

How to build, run, test and release Snap Spend. What the app does is in the [README](../README.md).

## Setup

You need:

- **JDK 17**. On the Linux PC (DECISIONS D51):
  ```sh
  export JAVA_HOME=~/.sdkman/candidates/java/17.0.10-tem PATH=$JAVA_HOME/bin:$PATH
  ```
- **Android SDK** with platform 37:
  ```sh
  export ANDROID_HOME=~/Android/Sdk
  ```
  `adb` lives in `~/Android/Sdk/platform-tools/` (add it to `PATH` or use the full path).
- A phone with **USB or Wireless debugging** on (Settings → Developer options).
- **Node** 24 and npm, only for the sync server.

## Run on the phone

```sh
cd kotlin-app && ./gradlew :app:installPreview
```

This installs **Snap Spend Preview** (`com.snapspend.app.preview`) next to the real app, with its own data, so it's safe
for testing. With two phones connected, set `ANDROID_SERIAL` to pick one. If you sign in to Sync in the preview, it
uses your real expenses.

Native code is built for `arm64-v8a` only, which both phones use (D32).

### Wireless debugging

1. Phone: Developer options → **Wireless debugging** → on.
2. First time on a PC: **Pair device with pairing code**, then on the PC: `adb pair <ip:port> <code>`.
3. Connect: `adb mdns services` lists the phone; `adb connect <ip:port>` (the port changes each time Wireless debugging restarts).

## Tests and checks

```sh
cd kotlin-app
./gradlew :core:test :app:testDebugUnitTest :app:lintDebug ktlintCheck
```

These include the byte-exact Daily Log golden tests (SPEC §6). For the sync server:

```sh
cd server
npm install
npm run typecheck
npm test
```

All must pass before a change is committed. Business logic lives in `kotlin-app/core` as pure Kotlin; screens stay thin.

Database changes: edit the Room entities, raise the version in `SnapSpendDatabase.kt` and add a migration.

## Build an APK to install

Raise `versionCode` and `versionName` in `kotlin-app/app/build.gradle.kts`, then:

```sh
cd kotlin-app && ./gradlew :app:assembleRelease
```

The APK is `kotlin-app/app/build/outputs/apk/release/app-release.apk`. Copy it to the phone and open it to install
(allow "Install unknown apps" for your file manager once), or run `adb install -r <apk>`.

### Publish a release

Versions are `major.minor.patch` (D165, D167): **patch** for bug fixes only (1.6.1), **minor** for new features (1.7.0),
**major** for a big rework (2.0.0). The version is the same in the app, the tag, the title and the file name.

1. Set the date of the version in `CHANGELOG.md` instead of "Unreleased"; its texts are those of `ReleaseNotes.kt`.
2. After building, attach the APK to a GitHub Release, with the version's list from the changelog as notes:

```sh
cp kotlin-app/app/build/outputs/apk/release/app-release.apk SnapSpend-1.6.0-20261226.apk
gh release create v1.6.0 SnapSpend-1.6.0-20261226.apk --target main \
  --title "Version 1.6.0" --notes "- What changed"
rm SnapSpend-1.6.0-20261226.apk
```

If the sync document gained fields (`server/src/shared/syncProtocol.ts`),
deploy the Worker first (`cd server && npx wrangler deploy`), then publish. To fetch an APK on a PC:
`gh release download --repo Ridzzz0Alam/snapspend --pattern '*.apk'`.

### Signing (DECISIONS D79)

Release APKs are signed with the owner's keystore, so later versions install as updates. The build
(`kotlin-app/app/build.gradle.kts`) reads these Gradle properties from **`~/.gradle/gradle.properties`** on the build PC (never from the repo):

```properties
SNAPSPEND_RELEASE_STORE_FILE=/home/<you>/keystores/snapspend-release.keystore
SNAPSPEND_RELEASE_STORE_PASSWORD=...
SNAPSPEND_RELEASE_KEY_ALIAS=snapspend
SNAPSPEND_RELEASE_KEY_PASSWORD=...
```

If they're missing, `assembleRelease` still works but signs with the debug key, so that APK can't update a properly signed install.
To build on another PC, copy the keystore file there and add the four lines.

Check an APK's signer with `~/Android/Sdk/build-tools/37.0.0/apksigner verify --print-certs <apk>`. The SHA-256 should
start `4A:D8:59:8B`.

- **Never commit** the keystore or the password (`*.keystore`, `*.jks` and `.env*` are gitignored).
- **Keep a copy** of the keystore file and its password off this PC (e.g. a password manager plus cloud storage). If you lose either one, you can't ship updates; you'd have to uninstall and restore from a backup.
- Debug builds are signed with the same key (D82), so a debug build installs over the release APK and back without
  losing data. Google sign-in only works in builds signed with this key.

Phone-specific settings, like the photo retention choice, aren't in the APK.

## Regenerating the icon and splash

The icon and splash images are drawn by a script (D77). Edit it, then run it and rebuild the app:

```sh
python3 scripts/make-icons.py   # needs Pillow; writes the Kotlin app's icon images
```

## README pictures

The pictures, GIF and video in `docs/media/` show the preview app with made-up expenses. Never use the real app for them: the repo is public.

## Folder layout

```
kotlin-app/core/  pure Kotlin logic: money, Daily Log formatting, totals, AI clients, sync format, backup, xlsx
kotlin-app/app/   the Android app: Room data, sync, Wallet import, daily total, photos, Compose screens
server/           the sync server (Cloudflare Worker, TypeScript) and its tests
scripts/          make-icons.py, make-tone.py
docs/             SPEC, PROGRESS, DECISIONS
```
