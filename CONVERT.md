# CONVERT.md: Snap Spend to native Kotlin

This is the complete plan for rewriting the Snap Spend Android app from Expo / React Native /
TypeScript into **native Kotlin (Jetpack Compose)**. The written instructions are for the agent
doing the conversion. A second agent reviews, fixes and tests each phase after it is handed back.

Decision (owner, 2026-12-15, DECISIONS D119): the **phone app** becomes 100% Kotlin. The **sync
server stays TypeScript** on Cloudflare Workers (`server/`). **Neon Postgres and R2 stay the
same.** Workers can't run JVM Kotlin, the server is about 650 lines, and it already works and costs
nothing to run.

---

## 0. Read first, every session

1. This file. While the conversion runs, it **overrides the "Stack" section of `CLAUDE.md`**.
   Every other rule in `CLAUDE.md` still applies (hard rules, git rules, no AI attribution).
2. `docs/SPEC.md`: features, data model, Gemini contract, Daily Log format (§6 golden tests).
3. `docs/DECISIONS.md` (D1 to D118 and later): every behaviour the owner already chose. Don't
   re-litigate them. When the TypeScript code and a decision disagree, **the TypeScript code wins**
   (it is what the owner uses every day), and you write the mismatch in `CONVERT-NOTES.md`.
4. The TypeScript source itself. **It is the behaviour reference.** Port behaviour from the code,
   not from memory or from what an expense app "usually" does.

Work on the **first phase in §6 that isn't finished**. At the end of every phase, stop and hand
back (see §7). Don't start the next phase until the reviewer says it passed.

---

## 1. Hard rules (do not break)

- **Money is `Long` (integer minor units), never `Double` or `Float`.** HUF in whole forints, and
  EUR / USD in cents (D117). Only quantities are `Double` (e.g. 0.792 kg). No `BigDecimal` math
  for stored money: parse to `Long` as soon as possible, using the same rounding as `src/lib/money.ts`.
- **Every LLM response is validated** (the Kotlin equivalent of the zod schemas in
  `src/lib/receiptSchema.ts`) before it touches the database. If it's invalid, show the error and
  allow a manual edit or retry. Never crash.
- **Never log, print or commit an API key or a device token.** Keys live in encrypted storage only (§4.6).
- **The Daily Log output must match SPEC §6 byte for byte.** The golden tests are the contract.
  Use `×` (U+00D7) and `−` (U+2212) exactly where the TypeScript does.
- **Business logic goes in pure Kotlin** (`core` module, no Android imports) with JUnit tests.
  Screens stay thin.
- **No em dashes (—) in any user-visible app text.** No separator dots, colons or arrows as
  decoration (D102). Copy every user-visible string from the TypeScript exactly.
- **Wording:** "expense" for saved spending, "receipt" only for the paper, scan or photo (D101).
- **Package name stays `com.snapspend.app`, and release builds are signed with the owner's
  existing keystore** (§4.8). Otherwise the new app can't install over the old one, the owner's
  data is lost, and Google sign-in breaks.
- **Do not change anything in `server/`** except the one move described in Phase 1, step 1.
  Don't deploy the Worker. Don't touch Neon or R2.
- **The owner's current app (`com.snapspend.app`, the React Native build) stays installed and in
  daily use on both phones for the whole conversion** (owner, 2026-12-15). Never uninstall it,
  install over it, or clear its data. All testing uses the preview build (`com.snapspend.app.preview`)
  beside it. It is replaced only in Phase 10, and only after the owner says the Kotlin app is done.
- **Do not delete the TypeScript app** until Phase 10. Both must build side by side until then.
- **Git:** small commits, conventional messages (`feat:`, `fix:`, `test:`, `chore:`), one per
  finished step. **No `Co-Authored-By` trailers, no "Generated with" lines, no AI names in commits,
  branches or PRs.** Don't push. The owner and reviewer push.
- `.env*`, `*.keystore`, `*.jks`, `credentials*`, `local.properties` stay git-ignored.
- If you are blocked (a build you can't fix after 2 attempts, a missing tool), stop and write it at
  the top of `CONVERT-NOTES.md` under `## BLOCKED`.

---

## 2. Target stack

| Concern | TypeScript today | Kotlin target |
|---|---|---|
| Language | TypeScript strict | Kotlin (latest stable), `allWarningsAsErrors` off, explicit API not needed |
| Build | Expo prebuild + Gradle | Plain Gradle, Kotlin DSL (`build.gradle.kts`), version catalog `gradle/libs.versions.toml` |
| UI | React Native + Expo Router | Jetpack Compose + Material 3, Navigation Compose (type-safe routes) |
| State | React hooks | `ViewModel` + `StateFlow`, collected with `collectAsStateWithLifecycle` |
| DI | none | Manual (an `AppContainer` in `Application`). **No Hilt/Koin**: keep it simple |
| Database | expo-sqlite + drizzle + `useLiveQuery` | **Room** (KSP), DAOs returning `Flow` for live lists |
| Key/value (non-secret) | expo-sqlite `kv-store` | Jetpack **DataStore (Preferences)** |
| Secrets | expo-secure-store | **EncryptedSharedPreferences** (androidx.security.crypto) or a Keystore AES/GCM wrapper |
| Scanner | react-native-document-scanner-plugin (ML Kit) | **ML Kit Document Scanner** (`play-services-mlkit-document-scanner`) directly |
| Gallery | expo-image-picker | Photo Picker (`ActivityResultContracts.PickMultipleVisualMedia`) |
| Resize/compress | expo-image-manipulator | `BitmapFactory` (inSampleSize) + `Bitmap.compress(JPEG, 70)`, long edge 1600 px, EXIF rotation applied |
| Files | expo-file-system | `context.filesDir` / `context.cacheDir` (**same paths as today**, §4.4) |
| HTTP | `fetch` | **OkHttp** (plain REST, no LLM SDKs) |
| JSON + validation | zod | **kotlinx.serialization** + hand-written validation functions returning a `Result`-style sealed type |
| Google sign-in | @react-native-google-signin | **Credential Manager** + `GetGoogleIdOption` / `GetSignInWithGoogleOption` (googleid library), server client id = `GOOGLE_WEB_CLIENT_ID` |
| Clipboard / share | expo-clipboard, `Share` | `ClipboardManager`, `Intent.ACTION_SEND` + `FileProvider` |
| Charts | react-native-gifted-charts | Compose `Canvas` (custom ring, half donut and bars). No chart library |
| Long lists | FlashList | `LazyColumn` with stable `key`s |
| Fonts | @expo-google-fonts (Inter, Google Sans Code) | Bundled TTFs in `res/font` (both are OFL) |
| Gradient | expo-linear-gradient | `Brush.linearGradient` |
| Haptics | expo-haptics wrapper (`src/lib/haptics.ts`) | `HapticFeedback` / `View.performHapticFeedback` |
| Background | JS intervals + native alarm | WorkManager for sync/photo jobs; keep `AlarmManager` for the daily total (already Kotlin) |
| Zip (xlsx) | fflate | `java.util.zip.ZipOutputStream` |
| Dates | JS `Date` + helpers in `src/lib/dates.ts` | `java.time` with **core library desugaring enabled** (minSdk 24 needs it). Zone `Europe/Budapest` wherever the TS assumes local time |
| Tests | Jest + sql.js | JUnit 5 (or 4) + kotlin.test for `core`; Room tests with Robolectric or in-memory Room |
| Lint | ESLint + Prettier | ktlint or Spotless (ktlint), Android Lint |

**SDK levels:** `minSdk 24`, `targetSdk` / `compileSdk` = latest stable. ABI: **arm64-v8a only** (D32).
**R8 minification and resource shrinking OFF** in release (D85: R8 broke the ML Kit scanner).
Use Context7 or official docs to get the **current** stable versions of every library. Don't pin
versions from memory.

---

## 3. Project layout

The Kotlin project lives in a new folder **`kotlin-app/`** at the repo root, so the old app keeps
building until the switch in Phase 10. (`android/` is generated by Expo prebuild and git-ignored.
Don't touch it.)

```
kotlin-app/
  settings.gradle.kts
  build.gradle.kts
  gradle/libs.versions.toml
  core/                      pure Kotlin/JVM module: NO android.* imports
    src/main/kotlin/com/snapspend/core/
      money/        Money.kt (money.ts), Currency
      format/       DailyLogFormat.kt (format.ts), number formatting
      receipt/      ReceiptSchema.kt (receiptSchema.ts), ReceiptPrompt.kt, Normalize.kt, ReviewDraft.kt
      llm/          Gemini.kt, ChatCompletions.kt, Anthropic.kt, OpenRouter.kt, LlmProviders.kt, ReceiptReader.kt
      totals/       Totals.kt, Insights.kt, Ranges.kt, MonthView.kt, HomeDays.kt, Calendar.kt, Dates.kt
      items/        PriceHistory.kt, Search.kt, Categories.kt
      balance/      Balance.kt, Transfers.kt
      wallet/       Wallet.kt
      sync/         SyncProtocol.kt, SyncApi.kt (HTTP behind an interface), PhotoSync.kt
      backup/       Backup format + merge rules
      export/       Xlsx.kt, ExportWorkbook.kt
      misc/         Retention.kt, ScanQueue.kt, Notifications.kt, Settings.kt, NativeError.kt, Themes.kt, PhotoGallery.kt
    src/test/kotlin/...      ports of every __tests__/*.test.ts that tests src/lib
    src/test/resources/      fixtures (golden logs, Gemini responses, sync JSON)
  app/                       Android application module, applicationId com.snapspend.app
    src/main/kotlin/com/snapspend/app/
      SnapSpendApp.kt, AppContainer.kt, MainActivity.kt
      data/db/      Room entities, DAOs, AppDatabase, LegacyImporter.kt
      data/         repositories (repository.ts, lists.ts, balance.ts, wallet.ts, sync.ts, photos.ts, backup.ts)
      data/prefs/   DataStore + secret store
      media/        Scanner, gallery import, image resize, photo cache, retention, export files
      sync/         SyncService, PhotoSyncRun, WorkManager workers
      wallet/       WalletNotificationService, WalletQueue, WalletService, WalletReview
      dailytotal/   DailyTotalScheduler, Receiver, Notifier
      ui/theme/     colours, typography (settingsType rule D118), shapes
      ui/components/  ports of src/components
      ui/screens/   one package per screen (§5)
    src/main/res/   icons, splash, fonts, raw/snapspend_ka_ching.wav, drawable/snapspend_ic_receipt.xml
    src/test/ and src/androidTest/   DAO, repository, importer and migration tests
```

---

## 4. Things that must carry over exactly

### 4.1 Database tables
Recreate every table, column, type, default, index and foreign key from `src/db/schema.ts` and
`src/db/migrations/*.sql` in Room entities: `receipts`, `items`, `adjustments`, `store_aliases`,
`categories`, `sync_state`, `photo_uploads`, `balance_entries`. Keep the **same table and column
names** (snake_case). Money columns are `Long`, `quantity` is `Double`, and booleans are `Boolean`
(stored 0/1). Text enums stay `String` in the DB and are mapped to Kotlin enums in the repository
layer, with unknown values kept rather than crashing. `PRAGMA foreign_keys = ON` (Room does this
for declared FKs). ON DELETE CASCADE on items and adjustments. Soft delete via `deleted_at` (D44):
every query for visible data filters `deleted_at IS NULL` exactly where the TS does.

Room database name: **`snapspend-room.db`** (new file). Room version starts at 1, and the exported
schema JSON is committed (`room.schemaLocation`).

### 4.2 Moving the owner's existing data (critical)
The installed app keeps its data in **`<filesDir>/SQLite/snapspend.db`** (expo-sqlite, drizzle
migrations, `user_version` 0). Room must **not** open that file directly. Write `LegacyImporter`:

1. On app start, before anything reads the DB: if `filesDir/SQLite/snapspend.db` exists **and**
   the marker `filesDir/SQLite/snapspend.db.imported` does not exist, then:
2. Open the old file read-only with `android.database.sqlite.SQLiteDatabase`.
3. In **one Room transaction**, copy every row of all 8 tables (column by column, by name; a column
   missing in an old file gets its default, e.g. `currency` → `HUF`).
4. Verify the row counts match per table. If they don't match, roll back, show an error screen
   ("Could not move your expenses. Nothing was changed.") with a "Send details" share button, and
   **leave the old file untouched**.
5. On success, write the marker file. **Never delete the old DB file** (it is the rollback). A later
   release may remove it after the owner says so.

Test it with a fixture DB built from `src/db/migrations/0000..0010` SQL (unit test with Robolectric),
including soft-deleted rows, EUR receipts, wallet rows, transfers and balance entries.

### 4.3 Key/value settings (expo-sqlite kv-store → DataStore)
Same keys, same meanings: `app_color_mode`, `home_hide_balance`, `notifications_shown`,
`daily_total_permission_asked`, `ai_provider`, `ollama_server`, `image_retention`,
`wallet_keep_both`, `sync_account`, `sync_last_synced_at`, `sync_last_error`. The old kv-store
lives in its own SQLite file under `filesDir/SQLite/` (find its name in the expo-sqlite source and
check it on the device). Import these keys once, like §4.2. If that fails, use defaults: none of
them is critical. Then write it in `CONVERT-NOTES.md`.

### 4.4 Files on disk (same paths)
- Receipt photos: `filesDir/receipts/<receiptId>/page-N.jpg` (`src/media/receiptImages.ts`). The
  `image_paths` column stores file URIs; the importer rewrites them only if the URI form differs
  (`file:///data/user/0/com.snapspend.app/files/...`). Keep reading both forms.
- Server photo cache: `cacheDir/server-photos/<receiptId>/<name>`.
- Wallet queue: `filesDir/wallet_queue.jsonl` (already Kotlin, `WalletQueue.kt`; same format).
- Exports go to `cacheDir` and are shared through a `FileProvider`.

### 4.5 Native modules already in Kotlin
`modules/wallet-listener` and `modules/daily-total` are already Kotlin. Move them into `app/`
(packages `com.snapspend.app.wallet` / `com.snapspend.app.dailytotal`) and remove the Expo Module
wrappers (`*Module.kt`, `expo-module.config.json`, `src/index.ts`). Keep:
- The `NotificationListenerService` declaration, intent filter and permission in the manifest.
- `DailyTotalReceiver` (boot, time change and alarm), exact alarm handling, the notification
  channel id, the sound `snapspend_ka_ching.wav`, and the icon.
- **`DailyTotalNotifier` opens `SQLite/snapspend.db` directly. Change it to read the new Room
  DB** (through a DAO, or with read-only SQL on `snapspend-room.db`). Keep its HUF-only total,
  pass reminders (D113) and wallet text identical.
- SharedPreferences names used by the scheduler stay the same, so the owner's schedule survives.

### 4.6 Secrets
expo-secure-store data can't be read reliably by a new app. **Decision: don't migrate secrets.**
After the update, the owner re-enters the LLM API key(s) and signs in to Sync once. Store them with
EncryptedSharedPreferences under the same key names (`sync_device_token`, and the per-provider key
names from `src/hooks/useLlmSettings.ts`). On first launch after the import, show one notice:
"Please enter your AI key again and sign in to Sync in Settings."

### 4.7 Sync with the Worker (wire format is a contract)
The Worker is unchanged, so the Kotlin client must send and accept **exactly** the JSON in
`src/lib/syncProtocol.ts` and `src/lib/syncApi.ts`:
- Base URL `SYNC_URL`, endpoints `GET /v1/health`, `POST /v1/login`, `POST /v1/sync`,
  `POST /v1/logout`, `GET /v1/devices`, `POST /v1/devices/revoke`, and `GET|PUT /v1/photos/...`
  (path from `photoKey`, each segment URL-encoded). Bearer device token header.
- Document kinds `receipt`, `categories`, `aliases`, `balance`. Field names camelCase exactly as
  in the zod schemas. Optional fields (`photos`, `walletKey`, `currency`, ...) may be **absent** in
  pulled docs: absent `currency` means `HUF`. Nullable fields are sent as JSON `null`, not omitted.
- Use `Json { ignoreUnknownKeys = true; explicitNulls = true; encodeDefaults = true }`. Integers
  must serialize as JSON integers (no `1.0`).
- Last write wins on **strictly newer** `updatedAt` (`shouldReplace`), pull cursor and `MAX_PULL`
  paging, and push batching exactly as in `src/db/sync.ts` and `src/sync/syncService.ts`.
- Error kinds and their user-visible messages from `SyncApiError` / `formatLastSynced`.

**Contract fixtures:** in Phase 1, generate JSON fixtures from the TypeScript side (a small
`scripts/export-sync-fixtures.ts` run with the existing Jest setup, or hand-copied from the
tests): one of each doc kind, including old docs without optional fields. Kotlin tests must
decode them and re-encode them to identical JSON (compare parsed trees). These fixtures also
protect the Worker later.

### 4.8 Signing and build
Port `plugins/withReleaseSigning.js` to `app/build.gradle.kts`: read `SNAPSPEND_RELEASE_STORE_FILE`,
`SNAPSPEND_RELEASE_STORE_PASSWORD`, `SNAPSPEND_RELEASE_KEY_ALIAS`, `SNAPSPEND_RELEASE_KEY_PASSWORD`
from Gradle properties (`~/.gradle/gradle.properties`, never in the repo). **Both release and
debug** use that key when present (D82), so debug and release install over each other and over the
current app. `versionCode` must be **higher** than the installed Expo build's. That build uses `versionCode 1`
(`android/app/build.gradle`), so start at `2`. Otherwise Android refuses the update.

### 4.9 Google sign-in
The OAuth Android client is tied to package `com.snapspend.app` plus the SHA-1 of the owner's key,
so it keeps working with the same key. Request an ID token for `GOOGLE_WEB_CLIENT_ID`
(`src/lib/syncApi.ts`) and send it to `POST /v1/login` with the device name, as today.

### 4.10 LLM providers
Port `src/lib/llmProviders.ts`, `gemini.ts`, `chatCompletions.ts`, `anthropic.ts`, `openrouter.ts`,
`receiptPrompt.ts` and `receiptReader.ts`: all six providers (gemini, openai, anthropic, opencode,
openrouter, ollama), the model lists, `modelApi` routing, the prompt text **verbatim** (SPEC §5),
the response schema, the 90 s timeout, one retry on 5xx/429/timeout with backoff, Gemini 3
`thinkingLevel: "low"` (D88), and the friendly error messages. Port the fixtures in
`__tests__/fixtures/gemini.ts` and the tests for each provider. Use OkHttp's `MockWebServer`
for the HTTP tests.

### 4.11 Backup and export
- Backup JSON (`src/db/backup.ts`): `format: "snapspend-backup"`, `version: 1`, same shape, same
  merge rules (D44, D72). **A backup made by the old app must import into the new app, and the
  other way round.** Test both with a fixture.
- XLSX export (`src/lib/xlsx.ts`, `exportWorkbook.ts`): same sheets, columns and number formats.
  Test by unzipping and comparing the XML parts with the TS output for the same fixture data.

---

## 5. File-by-file map

Port each file's behaviour, keep its public functions (in Kotlin naming), and port its tests.

**`src/lib` → `core` (pure, fully unit tested):** every file listed in §3. Each
`__tests__/<name>.test.ts` becomes `core/src/test/.../<Name>Test.kt` with **the same cases and
expected values**. 435 Jest tests exist today, and the Kotlin suite must cover every one of them
(write the mapping in `CONVERT-NOTES.md`). `__tests__/fixtures/golden.ts` becomes resource files,
byte for byte.

**`src/db` → `app/data`:** `schema.ts` → entities; `repository.ts`, `lists.ts`, `balance.ts`,
`wallet.ts`, `photos.ts`, `sync.ts`, `syncState.ts`, `backup.ts`, `seed.ts`/`seedData.ts`
(default categories, SPEC §3, D73), `ids.ts` (same id format) → repositories and DAOs.
Tests: `repository`, `balanceDb`, `lists`, `sync`, `backup`, `scanQueue`, `retention`,
`photoGallery`, `syncServer`-adjacent client logic.

**`src/hooks`, `src/sync`, `src/wallet`, `src/media`, `src/notifications` → ViewModels and services.**
- `useScanQueue` / `scanQueue.ts`: the background scan queue (scan → read → review) must keep
  working when the user leaves the screen. Use a process-wide queue in `AppContainer` plus a
  WorkManager job (or a foreground coroutine scope) for LLM calls.
- `useNow`: a ticker `Flow`. `useReceiptsVersion`: Room `Flow` invalidation replaces it.
- `walletService` (D78, D94, D100, D108: 3-minute delay, 30 s check while open), `walletReview`.
- `syncService` + `photoSyncRun`: periodic + on-demand sync, photo upload/download plan (D93).
- `photoRetention` (D74, D99), `photoCache`, `exportFiles`, `receiptImages`, `receiptPhotos`, `scanner`.

**`app/` screens → Compose screens (`ui/screens`).** Match every screen's layout, text, order and
behaviour to the current app (the Monex restyle, D115-D118):

| Expo Router file | Compose route |
|---|---|
| `(tabs)/_layout.tsx` | Bottom bar: Home, Daily Log, raised "+", Insights, Settings; "+" opens the AddSheet (Scan receipt, From gallery, Add expense, Add money). Bar height 64 + bottom inset (D112) |
| `(tabs)/index.tsx` | Home (HomeHero, main balance D106, month switcher, stat cards, days, bell D109) |
| `(tabs)/log.tsx` | Daily Log (range, copy, share) |
| `(tabs)/items.tsx` | Items (opened from Home's search, no tab) |
| `(tabs)/insights.tsx` | Insights |
| `(tabs)/settings.tsx` + `settings/*.tsx` | Settings and its sub screens: backup, categories, dailyTotal, developer, llm, photos, stores, sync, wallet |
| `receipt/[id].tsx` | Expense detail / edit |
| `review/[jobId].tsx` | Review a scan before saving |
| `expense/new.tsx` | Add expense (D116: Item, Category with Transfer and Pass, optional Store, 12-hour AM/PM time) |
| `item/[key].tsx` | Item price history |
| `balance/index.tsx`, `balance/entry.tsx` | Main balance (D105) |
| `notifications.tsx` | Notification box (D109), popup (D111) |
| `transfers.tsx` | Transfers (D113) |
| `wallet-match/[id].tsx` | Match a saved expense (D103) |
| `wallet-cloud/[id].tsx` | From Cloud (D114) |
| `+not-found.tsx`, `ErrorScreen` | Error screen |

**`src/components` → `ui/components`:** Themed `Text` with the `settingsType` rule (D118,
`src/constants/fonts.ts`), `ui.tsx` buttons and inputs (incl. `size="small"`), `form.tsx`,
`Dropdown`, `ReceiptForm`, `NotificationCard`/`Popup`, `Toast` (`showToast(message, tone)`),
dialogs (`DialogHost`, store), `ZoomableImage` (pinch zoom), `ScalePressable`, `Highlight`,
`Graphics`, `HomeHero`, `ScanQueueList`, `SettingsList`, `DevDataPanel`, `AddSheet`.
Colours from `src/constants/Colors.ts` / `src/lib/themes.ts` (System/Light/Dark).

**Leave out:** `app/+html.tsx`, `useColorScheme.web.ts`, `react-native-web`, iOS config, the Expo
config plugins (their effects move into Gradle, §2 and §4.8), and `metro`/`babel`/`eslint` configs.

---

## 6. Phases

Each phase ends with: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug ktlintCheck`
green, a commit, and a hand-back (§7). Phases 5 to 9 also need the app to launch on the OnePlus 7
with the **preview** build (`./gradlew installPreview`: package `com.snapspend.app.preview`,
name "Snap Spend Preview", installs beside the real app). **Never run `installDebug` or
`installRelease` on the OnePlus before Phase 10**: they use the real package and would replace
the owner's daily app. Composables are PascalCase (`.editorconfig` allows it for ktlint).

### Phase 1: Skeleton and shared contract
1. **Keep the Worker building without `src/`:** copy `src/lib/syncProtocol.ts` and
   `src/lib/photoSync.ts` to `server/src/shared/` and change the server's imports (`server/src/*.ts`
   and `__tests__/syncServer.test.ts`) to point there. Make `src/lib/*` re-export from the shared
   copies so there is one source of truth. `cd server && npm run typecheck` and `npx jest` must pass.
   This is the only change allowed in `server/`.
2. Create `kotlin-app/` (Gradle KTS, version catalog, `core` + `app` modules, minSdk 24, arm64
   only, desugaring on, R8 off, signing from §4.8, ktlint).
3. Empty Compose app that launches and shows "Snap Spend". App name, adaptive icon, monochrome
   icon and splash from `assets/images/` (same files as `app.json`).
4. Export the sync and backup JSON fixtures (§4.7, §4.11) into `core/src/test/resources/`.
5. Create `CONVERT-NOTES.md` (test mapping table, open questions, anything that differs).

### Phase 2: Core logic, money and Daily Log
`money`, `format` (Daily Log), `totals`, `dates`, `ranges`, `calendar`, `normalize`,
`categories`, `currency` behaviour, `homeDays`, `monthView`. Port the tests first, including the
**three SPEC §6 golden tests and the EUR/USD cases**, then the code. Every number-formatting case
from `money.test.ts` (thousands `,`, decimals for EUR/USD, negative values) must pass.

### Phase 3: Core logic, the rest
`receiptSchema` (validation and coercion, exactly as zod accepts or rejects), `receiptPrompt`,
`reviewDraft`, `insights`, `priceHistory`, `search`, `balance`, `transfers`, `wallet`
(descriptor parsing, matching, 3-minute readiness), `retention`, `scanQueue`, `notifications`,
`settings`, `nativeError`, `themes`, `photoGallery`, `photoSync`, `syncProtocol` (+ fixture round
trips), `xlsx`, `exportWorkbook`, backup parse and merge rules. All of their tests.

### Phase 4: LLM clients
All providers (§4.10) behind one `ReceiptReader` interface, OkHttp + MockWebServer tests ported
from `gemini.test.ts`, `geminiReceipt.test.ts`, `openrouter.test.ts`, `llmProviders.test.ts`.
API keys never appear in logs, exceptions or test output.

### Phase 5: Database, legacy import, settings storage
Room entities and DAOs (§4.1), repositories ported from `src/db/*` with their tests,
`LegacyImporter` (§4.2) with fixture tests, kv import (§4.3), DataStore, the secret store (§4.6),
seed defaults. A developer screen (like `settings/developer.tsx`) shows row counts, so the
reviewer can check the import on the phone.

### Phase 6: App shell, theme, components, Home, Daily Log
Theme (colours, Inter + Google Sans Code, the D118 type rule, System/Light/Dark), the bottom bar
and AddSheet, shared components, Home and Daily Log reading real data. The Daily Log's copy and
share text comes from `core` and must equal the old app's output for the same data.

### Phase 7: Scan, gallery, review, save, expense detail
ML Kit Document Scanner (full mode, gallery import allowed as today, page limit as in
`scanner.ts`), Photo Picker fallback, resize/compress (1600 px, q70, EXIF rotation), the scan queue
and review screen, save, the expense detail with edit and soft delete, Add expense (D116),
`ZoomableImage`, attaching a receipt to an existing expense.

### Phase 8: Items, Insights, Balance, Transfers, Notifications, Wallet
Items with price history, Insights with Canvas charts (ring, half donut, bars, Spends / Categories
tabs), Balance screens, Transfers, the bell + notification box + popup (D109-D111), Wallet listener
service + import + match + From Cloud (D78, D94, D100, D103, D108, D114), the daily total
notification reading Room (§4.5).

### Phase 9: Settings, sync, photos, backup, export
All Settings sub screens, the LLM settings (provider, model, key with masking), Google sign-in via
Credential Manager, sync service (periodic WorkManager + on demand + the 30 s foreground check),
the devices list and revoke, photo upload/download/cache (D93), photo retention, backup export and
import (compatible both ways), XLSX export, share sheet.

### Phase 10: Parity check and switch
1. Reviewer-led side-by-side check on the OnePlus (§8). Fix every difference.
2. Install the Kotlin release APK **over** the existing app on the OnePlus. The legacy import runs,
   and the counts must match the old app's developer panel. Sync works after signing in again.
3. Add `zod` to `server/package.json` (the Worker resolves it from the root `node_modules` today).
4. Only after the owner confirms: delete the React Native app (`app/`, `src/`, `__tests__/`
   except those still used by `server/`, `modules/`, `plugins/`, `package.json` and the other Expo
   configs), keep `server/` (with its own `package.json`, plus a Jest or Vitest setup for
   `syncServer.test.ts` moved into `server/`), update `CLAUDE.md` (stack, folder layout, commands),
   `README.md` and `docs/DECISIONS.md` (D119 done).
5. The S23 is updated last, and only when the owner asks.

---

## 7. Hand-back for review (end of every phase)

Stop and write at the top of `CONVERT-NOTES.md`:

```
## Phase N handed back (YYYY-MM-DD)
- What was ported (TS files → Kotlin files)
- Tests: ported count / total for this phase, any skipped and why
- Commands run and their result (copy the last lines of the Gradle output)
- Known gaps, guesses, differences from the TS behaviour
- Anything the reviewer must check on the phone
```

The reviewer (Claude Code) then reads the diff, runs the builds and tests, compares the logic with
the TypeScript, fixes bugs, installs on the OnePlus, and marks the phase **passed** or lists what
must change. Don't start the next phase before "passed".

---

## 8. Parity checklist (the reviewer runs it in Phase 10)

- [ ] Daily Log text for a week of the owner's real data is identical (diff old vs new copy output).
- [ ] Home month total, day totals, main balance and counts are identical for 3 months.
- [ ] Insights totals per category and per card are identical.
- [ ] A scan of a real Tesco, SPAR and Aldi receipt gives the same items and totals.
- [ ] EUR expense: amounts in cents, separate totals, never added to HUF.
- [ ] Transfer and pass behave as in D113 (balance yes, spending no, pass reminder at 23:30).
- [ ] A Google Wallet payment waits 3 minutes, links to a receipt saved meanwhile, and "No receipt" works.
- [ ] The daily total notification fires at the set time with the same text and sound.
- [ ] Sync: an edit on the new app reaches Neon and the S23 (old app) and the other way round. Deletes sync. Photos upload and download.
- [ ] A backup from the old app imports into the new one, and a new backup imports into the old one.
- [ ] Release APK installs over the old app with all data kept, and starts in < 2 s on the OnePlus 7.
- [ ] Lists stay smooth with 5,000+ items (use the developer seed).
- [ ] No em dashes or decorative separators anywhere in the UI. "Expense" wording everywhere.
- [ ] Light and dark mode on every screen. Touch targets ≥ 44 dp. Icon buttons have content descriptions.

---

## 9. Pitfalls the converting agent usually gets wrong

- Using `Double` for money, or `toInt()` on a `Long` amount. Don't.
- `String.format` with the device locale: Hungarian locale prints `,` as the decimal separator. Use
  `Locale.ROOT` everywhere in `core`, and write the thousands grouping by hand like `money.ts`.
- `String.format("%.3f", x)` to copy JS `toFixed(3)`: it rounds differently (0.7925 → `0.793`,
  JS gives `0.792`). Use `BigDecimal(x).setScale(n, RoundingMode.HALF_UP)`. Likewise
  `Double.toString()` prints `5.0E-4` where JS prints `0.0005`.
- Dropping a TypeScript generic (`<R extends ReceiptData>`): the UI then loses the row's id. Keep
  it as a Kotlin type parameter or a mapping lambda.
- **Java regex `\s` is ASCII only**, JS `\s` is Unicode (thin space, NBSP, BOM). When porting a
  TS regex with `\s`, use `JS_SPACE_CHARS` / `JS_SPACE` / `JS_SPACES` from `core/text/JsText.kt`.
- **A nullable field with `= null` that zod marks `.optional()` but not `.nullable()`** is sent as
  `null` (we use `explicitNulls`) and the Worker rejects the whole push. Give it a real default.
- **kotlinx.serialization accepts `"2"` for a number and `"true"` for a boolean**; zod doesn't.
  Run `strictTypeProblem` on raw JSON from outside before decoding.
- **`localeCompare`** is not `compareTo`: use `LOCALE_ORDER` (a `Collator`) for names.
- **Validating by hand instead of zod:** run the TS and the Kotlin on the same inputs and compare
  (`npx tsx` runs the TS schemas). Hand-written validators drift in the details.
- `LocalDate.now()` without a zone, or the device zone where the TS uses a fixed rule. Check `dates.ts`.
- kotlinx.serialization dropping `null` fields (set `explicitNulls = true`) or failing on
  unknown fields (set `ignoreUnknownKeys = true`). Sync breaks silently otherwise.
- JSON numbers: Gemini may return `1059.0` or `"1059"`. Accept exactly what the zod schema accepts
  (check `receiptSchema.ts` for coercion) and nothing more.
- Room opening the legacy file and "migrating" it. Never. Import into a new file (§4.2).
- Forgetting `deleted_at IS NULL` in one query: deleted expenses come back in totals.
- R8 left on: the scanner crashes in release only (D85).
- A different `versionCode` or signing key: the APK won't install over the old app.
- Translating user-visible strings "to sound better". Copy them exactly.
- Adding dependencies not in §2 (Hilt, Retrofit, chart libraries, Gson). Ask first in `CONVERT-NOTES.md`.
