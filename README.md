<p align="center">
  <img src="docs/logo.png" alt="Snap Spend logo" width="140">
</p>

# Snap Spend

A personal Android expense tracker that uses receipts to record spending in detail. Scan a receipt, let an AI model read it, check it, save it.
The app keeps every expense, item and receipt photo on the phone and makes a plain-text **Daily Log** you can copy or share.

Android only, sideloaded as an APK (not on the Play Store). Built and tested on a OnePlus 7 (Android 12);
the Samsung Galaxy S23 Ultra is the second target phone.

## What it does

- **Expenses:** scan a receipt or add one from the gallery, or enter an expense, pass or transfer by hand. Google Wallet
  payments can come in by themselves.
- **Cards:** every card has its own balance and currency (Ft, EUR or USD). An expense lowers the card it was paid with,
  found by its last 4 digits or picked under **Paid with**; cash and unknown cards lower the default card.
- **Main balance:** all cards together, on Home. Tap it for the cards, how the balance came about and the **Money records**:
  every time money was added or a balance was set, with the balance after or before it.
- **Look of a card:** the bank's design, one or two colours, or a photo. Take the photo or pick a screenshot from the gallery and
  fit it in the frame; the app covers the number, name and date before it keeps the picture, on this phone only.
- **Calendar:** tap the month on Home to see what was spent each day.
- **Daily Log, Analytics, Items, Excel export, backup and sync** between your phones.

## Documents

- What the app does, the data model, the Gemini prompt and the exact Daily Log format: [`docs/SPEC.md`](docs/SPEC.md)
- Build checklist and how each phase was verified: [`docs/PROGRESS.md`](docs/PROGRESS.md)
- What changed in each version: [`CHANGELOG.md`](CHANGELOG.md)
- Why things are the way they are (numbered D1, D2, …): [`docs/DECISIONS.md`](docs/DECISIONS.md)

## Install on a phone (no cable)

Each release APK is attached to a GitHub Release: **https://github.com/Ridzzz0Alam/snapspend/releases/latest**

1. Open the link above in the phone's browser.
2. Tap the `SnapSpend-<version>-<date>.apk` file under **Assets**.
3. Open the download. If Android asks, allow "Install unknown apps" for the browser or Files app (once).
   It installs over the existing app and keeps all data, because every release is signed with the same key (D79).
4. After the first install of a new build:
   - Android 13+ (the S23): allow notifications when Snap Spend asks, for the daily total (D98).
   - Settings → Google Wallet → turn on notification access (D94). On Samsung, if it says the setting is
     restricted: App info → ⋮ → Allow restricted settings, then try again.

No API keys are inside the APK; keys are entered in the app's Settings.

## Stack

Native Kotlin: Jetpack Compose, Room, DataStore, WorkManager, ML Kit document scanner, OkHttp and
kotlinx.serialization, with JUnit and Robolectric tests. Gemini is called through its plain REST API.
The sync server (`server/`) is a TypeScript Cloudflare Worker with Neon Postgres and R2.

The app was React Native until December 2026 (D119, D120). That code is in the git history.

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

## Gemini API key

Snap Spend reads receipts with Google Gemini, so it needs your own API key (from Google AI Studio).

In the app: Settings → **Gemini** → paste the key → **Test key**. It is stored encrypted on the phone, never in the code or
in git. The model name is also set there (default `gemini-3.8-flash`, D48).

Never paste the key into code, commits, screenshots or issue reports.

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

Versions are `major.minor.patch` (D165): **patch** for bug fixes only (2.7.1), **minor** for new features (2.8.0),
**major** for a big rework (3.0.0). The version is the same in the app, the tag, the title and the file name.

1. Set the date of the version in `CHANGELOG.md` instead of "Unreleased"; its texts are those of `ReleaseNotes.kt`.
2. After building, attach the APK to a GitHub Release, with the version's list from the changelog as notes:

```sh
cp kotlin-app/app/build/outputs/apk/release/app-release.apk SnapSpend-2.7.0-20261226.apk
gh release create v2.7.0 SnapSpend-2.7.0-20261226.apk --target main \
  --title "Version 2.7.0" --notes "- What changed"
rm SnapSpend-2.7.0-20261226.apk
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

## Backup and restore

Everything lives only on the phone, so back up regularly, and always before uninstalling or switching phones.

**Back up:** Settings → **Backup & export** → **Back up now** → save or send it somewhere off the phone (Drive, email to yourself…).
The file has all receipts, items, adjustments, categories, store names, cards and balances. **Receipt photos and card photos
are not included.**

**Restore:** Settings → **Backup & export** → **Import backup** → pick the JSON file. Import **merges** instead of
replacing (D44, D72): receipts that aren't on the phone are added, a receipt that exists on both is kept in whichever
version was edited last, deletes carry over, and importing the same file twice changes nothing.

**Excel:** **Export to Excel** makes an `.xlsx` with an Items sheet and a Receipts sheet (D71). It's for reading and
spreadsheets, not for restoring.

## Regenerating the icon and splash

The icon and splash images are drawn by a script (D77). Edit it, then run it and rebuild the app:

```sh
python3 scripts/make-icons.py   # needs Pillow; writes the Kotlin app's icon images
```

## Folder layout

```
kotlin-app/core/  pure Kotlin logic: money, Daily Log formatting, totals, AI clients, sync format, backup, xlsx
kotlin-app/app/   the Android app: Room data, sync, Wallet import, daily total, photos, Compose screens
server/           the sync server (Cloudflare Worker, TypeScript) and its tests
scripts/          make-icons.py, make-tone.py
docs/             SPEC, PROGRESS, DECISIONS
```
