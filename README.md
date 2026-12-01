# Snap Spend

A personal Android expense tracker that uses receipts to record spending in detail. Scan a receipt, let an AI model read it, check it, save it.
The app keeps every expense, item and receipt photo on the phone and makes a plain-text **Daily Log** you can copy or share.

Android only, sideloaded as an APK (not on the Play Store). Built and tested on a OnePlus 7 (Android 12);
the Samsung Galaxy S23 Ultra is the second target phone.

- What the app does, the data model, the Gemini prompt and the exact Daily Log format: [`docs/SPEC.md`](docs/SPEC.md)
- Build checklist and how each phase was verified: [`docs/PROGRESS.md`](docs/PROGRESS.md)
- Why things are the way they are (numbered D1, D2, …): [`docs/DECISIONS.md`](docs/DECISIONS.md)

## Install on a phone (no cable)

Each release APK is attached to a GitHub Release: **https://github.com/Ridzzz0Alam/snapspend/releases/latest**

1. On the phone, sign in to GitHub in the browser (or the GitHub app). The repo is private, so the download
   only works for an account with access to it.
2. Open the link above and tap the `snapspend-<date>.apk` file under **Assets**.
3. Open the download. If Android asks, allow "Install unknown apps" for the browser or Files app (once).
   It installs over the existing app and keeps all data, because every release is signed with the same key (D79).
4. After the first install of a new build:
   - Android 13+ (the S23): allow notifications when Snap Spend asks, for the daily total (D98).
   - Settings → Google Wallet → turn on notification access (D94). On Samsung, if it says the setting is
     restricted: App info → ⋮ → Allow restricted settings, then try again.

No API keys are inside the APK (the `.env` Gemini key is development builds only, D52); keys are entered in the app's Settings.

## Stack

Expo SDK 58 + React Native + TypeScript (strict), Expo Router, `expo-sqlite` + `drizzle-orm`,
ML Kit document scanner (`react-native-document-scanner-plugin`), Gemini through plain `fetch`, `zod`,
`react-native-gifted-charts`, Jest. The app is a **development build**, not Expo Go, because the scanner is a native module.

## Setup

You need:

- **Node** 24 and npm
- **JDK 17**. Newer JDKs break the Gradle build. On the Linux PC (DECISIONS D51):
  ```sh
  export JAVA_HOME=~/.sdkman/candidates/java/17.0.10-tem PATH=$JAVA_HOME/bin:$PATH
  ```
- **Android SDK** with platform 37, build-tools 37.0.0, NDK 27.1.12297006 and **CMake 3.31.6** (D35):
  ```sh
  export ANDROID_HOME=~/Android/Sdk
  ```
  `adb` lives in `~/Android/Sdk/platform-tools/` (add it to `PATH` or use the full path).
- A phone with **USB or Wireless debugging** on (Settings → Developer options).

Then:

```sh
git clone git@github.com:Ridzzz0Alam/snapspend.git
cd snapspend
npm install
cp .env.example .env   # optional, see "Gemini API key" below
```

## Run on the phone

### First time, or after a native change

Rebuild the app whenever a native module, `app.json`, a config plugin or the icon / splash changes (about 7–8 minutes):

```sh
CI=1 npx expo prebuild --platform android --no-install
cd android && ./gradlew :app:assembleDebug && cd ..
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

`npx expo run:android` does the same in one step, but it can get confused when the phone shows up twice in `adb devices` (by IP and by mDNS name).
Native code is built for `arm64-v8a` only, which both phones use (D32). The `android/` folder is generated, so don't edit it by hand.

### Everyday (JavaScript changes)

```sh
npx expo start --dev-client
adb reverse tcp:8081 tcp:8081
```

Then open Snap Spend on the phone; it loads the code from Metro on the PC. Saving a file reloads the app.
Metro reads `.env` only when it starts, so restart it after editing that file.

### Wireless debugging

1. Phone: Developer options → **Wireless debugging** → on.
2. First time on a PC: **Pair device with pairing code**, then on the PC: `adb pair <ip:port> <code>`.
3. Connect: `adb mdns services` lists the phone; `adb connect <ip:port>` (the port changes each time Wireless debugging restarts).

## Gemini API key

Snap Spend reads receipts with Google Gemini, so it needs your own API key (from Google AI Studio).

- **In the app (normal way):** Settings → **Gemini** → paste the key → **Test key**. It is stored encrypted on the phone
  with `expo-secure-store`, never in the code or in git. The model name is also set there (default `gemini-3.8-flash`, D48).
- **For development only:** put it in `.env` as `EXPO_PUBLIC_GEMINI_API_KEY=...`. Debug builds use it only when no key is
  saved in Settings, and release builds ignore it (D52). `.env` is gitignored; never commit it.

Never paste the key into code, commits, screenshots or issue reports.

## Tests and checks

```sh
npx tsc --noEmit      # typecheck
npx eslint app src __tests__
npx jest              # unit tests, incl. the byte-exact Daily Log golden tests (SPEC §6)
```

All three must pass before a change is committed. Business logic lives in `src/lib/` as pure TypeScript with tests in `__tests__/`; screens in `app/` stay thin.

Database changes: edit `src/db/schema.ts`, then `npm run db:generate` to create a migration in `src/db/migrations/`. Migrations run when the app starts.

## Build an APK to install

```sh
CI=1 npx expo prebuild --platform android --no-install
cd android && ./gradlew assembleRelease
```

The APK is `android/app/build/outputs/apk/release/app-release.apk`. Copy it to the phone and open it to install
(allow "Install unknown apps" for your file manager once), or run `adb install -r <apk>`.

### Publish a release

After building, attach the APK to a GitHub Release so the phones can download it (see "Install on a phone"):

```sh
cp android/app/build/outputs/apk/release/app-release.apk snapspend-2026-12-01.apk
gh release create v2026.12.01 snapspend-2026-12-01.apk --target main \
  --title "Snap Spend 2026-12-01" --notes "What changed"
rm snapspend-2026-12-01.apk
```

Use the build date in the tag and file name. If the sync document gained fields (`src/lib/syncProtocol.ts`),
deploy the Worker first (`cd server && npx wrangler deploy`), then publish. To fetch an APK on a PC:
`gh release download --repo Ridzzz0Alam/snapspend --pattern '*.apk'`.

### Signing (DECISIONS D79)

Release APKs are signed with the owner's keystore, so later versions install as updates. The config plugin
`plugins/withReleaseSigning.js` reads these Gradle properties from **`~/.gradle/gradle.properties`** on the build PC (never from the repo):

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
The file has all receipts, items, adjustments, categories and store names. **Receipt photos are not included.**

**Restore:** Settings → **Backup & export** → **Import backup** → pick the JSON file. Import **merges** instead of
replacing (D44, D72): receipts that aren't on the phone are added, a receipt that exists on both is kept in whichever
version was edited last, deletes carry over, and importing the same file twice changes nothing.

**Excel:** **Export to Excel** makes an `.xlsx` with an Items sheet and a Receipts sheet (D71). It's for reading and
spreadsheets, not for restoring.

## Regenerating the icon and splash

The icon and splash images are drawn by a script (D77). Edit it, then run it and do a native rebuild:

```sh
python3 scripts/make-icons.py   # needs Pillow; writes assets/images/*.png
```

## Folder layout

```
app/              screens (Expo Router): (tabs)/ Home, Scan, Daily Log, Items, Insights, Settings;
                  receipt/[id], review/[jobId], expense/new, item/[key], settings/*
src/lib/          pure logic: money, Daily Log formatting, totals, Gemini client + zod schema, xlsx…
src/db/           drizzle schema, client, repository, backup import/export, migrations
src/media/        photos and export files on the phone
src/components/   shared UI
src/hooks/        React hooks
src/constants/    colours, fonts
plugins/          local Expo config plugins (arm64-only build, CMake path)
scripts/          make-icons.py
__tests__/        Jest unit tests
docs/             SPEC, PROGRESS, DECISIONS
```
